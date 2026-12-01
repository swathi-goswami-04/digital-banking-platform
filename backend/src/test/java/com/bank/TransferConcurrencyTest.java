package com.bank;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import static org.junit.jupiter.api.Assertions.*;

/** Runs the real service against a real PostgreSQL to prove locking + idempotency hold under contention. */
@Testcontainers
@SpringBootTest(classes = Api.class, properties = {
    "spring.cache.type=none", "spring.kafka.listener.auto-startup=false",
    "spring.kafka.bootstrap-servers=localhost:1", "spring.kafka.producer.properties.max.block.ms=300"})
class TransferConcurrencyTest {
    @Container static PostgreSQLContainer<?> pg = new PostgreSQLContainer<>("postgres:16");
    @DynamicPropertySource static void props(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", pg::getJdbcUrl);
        r.add("spring.datasource.username", pg::getUsername);
        r.add("spring.datasource.password", pg::getPassword);
    }

    @Autowired TransferService transfers; @Autowired UserRepo users; @Autowired WalletRepo wallets; @Autowired LedgerRepo ledger;

    UUID verifiedUser() {
        AppUser u = new AppUser(); u.email = UUID.randomUUID() + "@t.dev"; u.passwordHash = "x"; u.kycStatus = "VERIFIED";
        return users.save(u).id;
    }
    Wallet wallet(UUID user, String bal) { Wallet w = new Wallet(); w.userId = user; w.balance = new BigDecimal(bal); return wallets.save(w); }
    BigDecimal bal(Wallet w) { return wallets.findById(w.id).orElseThrow().balance; }

    /** Runs tasks simultaneously; returns how many completed without exception. */
    int race(List<Callable<Object>> tasks) throws Exception {
        ExecutorService ex = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch go = new CountDownLatch(1); AtomicInteger ok = new AtomicInteger();
        List<Future<?>> fs = new ArrayList<>();
        for (var t : tasks) fs.add(ex.submit(() -> { go.await(); try { t.call(); ok.incrementAndGet(); } catch (Exception ignored) {} return null; }));
        go.countDown();
        for (var f : fs) f.get(60, TimeUnit.SECONDS);
        ex.shutdown();
        return ok.get();
    }

    @Test void fiftyParallelTransfersNeverOverdraw() throws Exception {
        UUID u = verifiedUser(); Wallet a = wallet(u, "100"), b = wallet(verifiedUser(), "0");
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 50; i++) { String k = "k" + i;
            tasks.add(() -> transfers.transfer(u, a.id, b.id, new BigDecimal("10"), k)); }
        int ok = race(tasks);
        assertEquals(10, ok, "only 10 x 10 fits in a balance of 100");
        assertEquals(0, BigDecimal.ZERO.compareTo(bal(a)));
        assertEquals(0, new BigDecimal("100").compareTo(bal(b)));
    }

    @Test void sameIdempotencyKeyMovesMoneyOnce() throws Exception {
        UUID u = verifiedUser(); Wallet a = wallet(u, "100"), b = wallet(verifiedUser(), "0");
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 10; i++) tasks.add(() -> transfers.transfer(u, a.id, b.id, new BigDecimal("10"), "same-key"));
        race(tasks);
        assertEquals(0, new BigDecimal("90").compareTo(bal(a)));
        assertEquals(1, ledger.findByWalletIdOrderByCreatedAtDesc(a.id).stream().filter(e -> e.type.equals("DEBIT")).count());
    }

    @Test void oppositeDirectionTransfersDoNotDeadlockAndConserveMoney() throws Exception {
        UUID ua = verifiedUser(), ub = verifiedUser(); Wallet a = wallet(ua, "1000"), b = wallet(ub, "1000");
        List<Callable<Object>> tasks = new ArrayList<>();
        for (int i = 0; i < 40; i++) { String k = "d" + i;
            tasks.add(() -> transfers.transfer(ua, a.id, b.id, new BigDecimal("5"), k + "a"));
            tasks.add(() -> transfers.transfer(ub, b.id, a.id, new BigDecimal("3"), k + "b")); }
        assertEquals(80, race(tasks), "no transfer should fail or deadlock");
        assertEquals(0, new BigDecimal("2000").compareTo(bal(a).add(bal(b))));
    }
}
