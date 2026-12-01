package com.bank;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.*;
import org.springframework.http.HttpStatus;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
class WalletService {
    static final Logger log = LoggerFactory.getLogger(WalletService.class);
    final WalletRepo wallets; final LedgerRepo ledger; final OutboxRepo outbox; final ObjectMapper om;
    WalletService(WalletRepo w, LedgerRepo l, OutboxRepo o, ObjectMapper om) { wallets = w; ledger = l; outbox = o; this.om = om; }

    static ResponseStatusException bad(String m) { return new ResponseStatusException(HttpStatus.BAD_REQUEST, m); }

    Wallet lockOwned(UUID walletId, UUID userId) {
        List<Wallet> l = wallets.lockAll(List.of(walletId));
        if (l.isEmpty() || !l.get(0).userId.equals(userId)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "wallet");
        return l.get(0);
    }
    void entry(String ref, UUID wid, String type, String kind, BigDecimal amt) {
        LedgerEntry e = new LedgerEntry(); e.txRef = ref; e.walletId = wid; e.type = type; e.kind = kind; e.amount = amt;
        ledger.save(e);
    }
    void event(String type, Map<String, Object> data) {
        try { OutboxEvent o = new OutboxEvent(); o.type = type; o.payload = om.writeValueAsString(data); outbox.save(o); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    @Transactional public Wallet create(UUID userId) { Wallet w = new Wallet(); w.userId = userId; return wallets.save(w); }

    /** Simulated payment gateway: declines anything above 100,000. */
    @Transactional public String topUp(UUID userId, UUID walletId, BigDecimal amt) {
        if (amt.signum() <= 0 || amt.compareTo(new BigDecimal("100000")) > 0) throw bad("Gateway declined");
        Wallet w = lockOwned(walletId, userId);
        if (!w.status.equals("ACTIVE")) throw bad("Wallet frozen");
        w.balance = w.balance.add(amt);
        String ref = "TOP-" + UUID.randomUUID();
        entry(ref, w.id, "CREDIT", "TOPUP", amt);
        event("TOPUP_COMPLETED", Map.of("txRef", ref, "userId", userId.toString(), "amount", amt));
        return ref;
    }
    @Transactional public String withdraw(UUID userId, UUID walletId, BigDecimal amt) {
        if (amt.signum() <= 0) throw bad("Invalid amount");
        Wallet w = lockOwned(walletId, userId);
        if (!w.status.equals("ACTIVE")) throw bad("Wallet frozen");
        if (w.balance.compareTo(amt) < 0) throw bad("Insufficient funds");
        w.balance = w.balance.subtract(amt);
        String ref = "WDR-" + UUID.randomUUID();
        entry(ref, w.id, "DEBIT", "WITHDRAWAL", amt);
        event("WITHDRAWAL_COMPLETED", Map.of("txRef", ref, "userId", userId.toString(), "amount", amt));
        return ref;
    }
    @Transactional public void setFrozen(UUID userId, UUID walletId, boolean frozen) {
        lockOwned(walletId, userId).status = frozen ? "FROZEN" : "ACTIVE";
    }
}

@Service
class TransferService {
    final WalletRepo wallets; final UserRepo users; final IdemRepo idem; final WalletService ws; final MeterRegistry metrics;
    TransferService(WalletRepo w, UserRepo u, IdemRepo i, WalletService ws, MeterRegistry m) { wallets = w; users = u; idem = i; this.ws = ws; metrics = m; }

    @Transactional
    public String transfer(UUID userId, UUID from, UUID to, BigDecimal amt, String idemKey) {
        if (idemKey != null) { var prior = idem.findById(userId + ":" + idemKey); if (prior.isPresent()) return prior.get().txRef; }
        if (amt == null || amt.signum() <= 0) throw WalletService.bad("Invalid amount");
        if (from.equals(to)) throw WalletService.bad("Cannot transfer to same wallet");
        if (!"VERIFIED".equals(users.findById(userId).orElseThrow().kycStatus)) throw WalletService.bad("KYC required");

        Map<UUID, Wallet> locked = new HashMap<>();
        wallets.lockAll(List.of(from, to)).forEach(w -> locked.put(w.id, w));   // ordered locks
        if (idemKey != null) { var prior = idem.findById(userId + ":" + idemKey); if (prior.isPresent()) return prior.get().txRef; }   // re-check while holding the lock
        Wallet src = locked.get(from), dst = locked.get(to);
        if (src == null || dst == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "wallet");
        if (!src.userId.equals(userId)) throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Not your wallet");
        if (!src.status.equals("ACTIVE") || !dst.status.equals("ACTIVE")) throw WalletService.bad("Wallet frozen");
        if (src.balance.compareTo(amt) < 0) { metrics.counter("transfers.failed").increment(); throw WalletService.bad("Insufficient funds"); }

        src.balance = src.balance.subtract(amt);
        dst.balance = dst.balance.add(amt);
        String ref = "TXN-" + UUID.randomUUID();
        ws.entry(ref, from, "DEBIT", "TRANSFER", amt);
        ws.entry(ref, to, "CREDIT", "TRANSFER", amt);
        ws.event("TRANSFER_COMPLETED", Map.of("txRef", ref, "senderUserId", src.userId.toString(),
            "receiverUserId", dst.userId.toString(), "amount", amt));          // outbox: same DB tx
        if (idemKey != null) { var r = new IdempotencyRecord(); r.key = userId + ":" + idemKey; r.userId = userId; r.txRef = ref; idem.save(r); }
        metrics.counter("transfers.completed").increment();
        return ref;
    }
}

/** Transactional outbox relay: DB -> Kafka, at-least-once. */
@Service
class OutboxPublisher {
    static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);
    final OutboxRepo repo; final KafkaTemplate<String, String> kafka;
    OutboxPublisher(OutboxRepo r, KafkaTemplate<String, String> k) { repo = r; kafka = k; }

    @Scheduled(fixedDelay = 1000) @Transactional
    void relay() {
        for (OutboxEvent e : repo.findTop50ByPublishedFalseOrderByCreatedAt()) {
            try { kafka.send("bank-events", e.type, e.payload).get(); e.published = true; }
            catch (Exception ex) { log.warn("outbox publish failed, will retry: {}", ex.getMessage()); return; }
        }
    }
}

@Service
class NotificationConsumer {
    static final Logger log = LoggerFactory.getLogger("AUDIT");
    @KafkaListener(topics = "bank-events")
    void on(org.apache.kafka.clients.consumer.ConsumerRecord<String, String> r) {
        log.info("NOTIFY event={} payload={}", r.key(), r.value());   // plug email/SMS/push here
    }
}

@Service
class RecurringScheduler {
    final RecurringRepo repo; final TransferService transfers;
    RecurringScheduler(RecurringRepo r, TransferService t) { repo = r; transfers = t; }
    @Scheduled(fixedDelay = 60_000)
    void run() {
        for (RecurringPayment p : repo.findByActiveTrueAndNextRunBefore(Instant.now())) {
            try {
                transfers.transfer(p.userId, p.fromWalletId, p.toWalletId, p.amount, "rec-" + p.id + "-" + p.nextRun.getEpochSecond());
                p.nextRun = p.nextRun.plus(p.intervalDays, ChronoUnit.DAYS);
            } catch (Exception e) { p.active = false; }   // simple policy: pause on failure
            repo.save(p);
        }
    }
}
