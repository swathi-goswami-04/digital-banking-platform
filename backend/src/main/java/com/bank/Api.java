package com.bank;

import jakarta.validation.constraints.*;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.*;
import org.springframework.http.*;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

@SpringBootApplication @EnableScheduling @EnableCaching
public class Api { public static void main(String[] a) { SpringApplication.run(Api.class, a); } }

record RegisterReq(@Email String email, @Size(min = 8) String password, @NotBlank String fullName) {}
record LoginReq(String email, String password) {}
record AmountReq(@NotNull @DecimalMin("0.01") BigDecimal amount) {}
record TransferReq(@NotNull UUID fromWalletId, @NotNull UUID toWalletId, @NotNull @DecimalMin("0.01") BigDecimal amount) {}
record RecurringReq(@NotNull UUID fromWalletId, @NotNull UUID toWalletId, @NotNull @DecimalMin("0.01") BigDecimal amount, @Min(1) int intervalDays) {}

@RestController @RequestMapping("/api/auth")
class AuthController {
    final UserRepo users; final PasswordEncoder enc; final JwtService jwt; final String adminEmail; final RateLimiter rl;
    AuthController(UserRepo u, PasswordEncoder e, JwtService j, @Value("${app.admin-email}") String a, RateLimiter rl) { users = u; enc = e; jwt = j; adminEmail = a; this.rl = rl; }

    @PostMapping("/register") Map<String, Object> register(@RequestBody @jakarta.validation.Valid RegisterReq r) {
        if (users.findByEmail(r.email()).isPresent()) throw new ResponseStatusException(HttpStatus.CONFLICT, "Email taken");
        AppUser u = new AppUser(); u.email = r.email(); u.fullName = r.fullName(); u.passwordHash = enc.encode(r.password());
        if (r.email().equalsIgnoreCase(adminEmail)) u.role = "ADMIN";
        users.save(u);
        return Map.of("id", u.id, "kycStatus", u.kycStatus);
    }
    @PostMapping("/login") Map<String, String> login(@RequestBody LoginReq r, HttpServletRequest req) {
        rl.check("login-ip", req.getRemoteAddr(), 20, Duration.ofMinutes(1));
        rl.check("login-email", String.valueOf(r.email()).toLowerCase(), 5, Duration.ofMinutes(1));
        AppUser u = users.findByEmail(r.email()).filter(x -> enc.matches(r.password(), x.passwordHash))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Bad credentials"));
        return Map.of("token", jwt.issue(u));
    }
    /** Simulated KYC: any submission with a 10+ char document number passes. */
    @PostMapping("/kyc") Map<String, String> kyc(Authentication a, @RequestBody Map<String, String> body) {
        AppUser u = users.findById(UUID.fromString(a.getName())).orElseThrow();
        if (body.getOrDefault("documentNumber", "").length() < 10) throw WalletService.bad("KYC rejected");
        u.kycStatus = "VERIFIED"; users.save(u);
        return Map.of("kycStatus", u.kycStatus);
    }
}

@RestController @RequestMapping("/api/wallets")
class WalletController {
    final WalletService ws; final WalletRepo wallets; final LedgerRepo ledger;
    WalletController(WalletService ws, WalletRepo w, LedgerRepo l) { this.ws = ws; wallets = w; ledger = l; }
    static UUID uid(Authentication a) { return UUID.fromString(a.getName()); }

    @PostMapping Wallet create(Authentication a) { return ws.create(uid(a)); }
    @GetMapping List<Wallet> mine(Authentication a) { return wallets.findByUserId(uid(a)); }
    @PostMapping("/{id}/topup") Map<String, String> topup(Authentication a, @PathVariable UUID id, @RequestBody @jakarta.validation.Valid AmountReq r) { return Map.of("txRef", ws.topUp(uid(a), id, r.amount())); }
    @PostMapping("/{id}/withdraw") Map<String, String> withdraw(Authentication a, @PathVariable UUID id, @RequestBody @jakarta.validation.Valid AmountReq r) { return Map.of("txRef", ws.withdraw(uid(a), id, r.amount())); }
    @PostMapping("/{id}/freeze") void freeze(Authentication a, @PathVariable UUID id) { ws.setFrozen(uid(a), id, true); }
    @PostMapping("/{id}/unfreeze") void unfreeze(Authentication a, @PathVariable UUID id) { ws.setFrozen(uid(a), id, false); }

    List<LedgerEntry> history(Authentication a, UUID id) {
        if (wallets.findById(id).filter(w -> w.userId.equals(uid(a))).isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return ledger.findByWalletIdOrderByCreatedAtDesc(id);
    }
    @GetMapping("/{id}/transactions") List<LedgerEntry> transactions(Authentication a, @PathVariable UUID id) { return history(a, id); }
    @GetMapping(value = "/{id}/statement", produces = "text/csv") ResponseEntity<String> statement(Authentication a, @PathVariable UUID id) {
        String csv = "date,txRef,kind,type,amount\n" + history(a, id).stream()
            .map(e -> String.join(",", e.createdAt.toString(), e.txRef, e.kind, e.type, e.amount.toPlainString()))
            .collect(Collectors.joining("\n"));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=statement.csv").body(csv);
    }
}

@RestController @RequestMapping("/api")
class TransferController {
    final TransferService ts; final RecurringRepo rec; final RateLimiter rl;
    TransferController(TransferService t, RecurringRepo r, RateLimiter rl) { ts = t; rec = r; this.rl = rl; }

    @PostMapping("/transfers")
    Map<String, String> transfer(Authentication a, @RequestHeader("Idempotency-Key") String key, @RequestBody @jakarta.validation.Valid TransferReq r) {
        rl.check("transfer", a.getName(), 20, Duration.ofMinutes(1));
        return Map.of("txRef", ts.transfer(WalletController.uid(a), r.fromWalletId(), r.toWalletId(), r.amount(), key));
    }
    @PostMapping("/recurring") RecurringPayment create(Authentication a, @RequestBody @jakarta.validation.Valid RecurringReq r) {
        RecurringPayment p = new RecurringPayment();
        p.userId = WalletController.uid(a); p.fromWalletId = r.fromWalletId(); p.toWalletId = r.toWalletId();
        p.amount = r.amount(); p.intervalDays = r.intervalDays(); p.nextRun = Instant.now();
        return rec.save(p);
    }
    @GetMapping("/recurring") List<RecurringPayment> list(Authentication a) { return rec.findByUserId(WalletController.uid(a)); }
    @DeleteMapping("/recurring/{id}") void cancel(Authentication a, @PathVariable UUID id) {
        rec.findById(id).filter(p -> p.userId.equals(WalletController.uid(a))).ifPresent(p -> { p.active = false; rec.save(p); });
    }
}

@RestController @RequestMapping("/api/admin")
class AdminController {
    final UserRepo users; final WalletRepo wallets; final LedgerRepo ledger; final BigDecimal threshold;
    AdminController(UserRepo u, WalletRepo w, LedgerRepo l, @Value("${app.suspicious-threshold}") BigDecimal t) { users = u; wallets = w; ledger = l; threshold = t; }

    @Cacheable("adminStats") @GetMapping("/stats")
    HashMap<String, Object> stats() {
        HashMap<String, Object> m = new HashMap<>();
        m.put("users", users.count()); m.put("wallets", wallets.count()); m.put("ledgerEntries", ledger.count());
        m.put("frozenWallets", wallets.findAll().stream().filter(w -> w.status.equals("FROZEN")).count());
        return m;
    }
    @GetMapping("/users") List<AppUser> users() { return users.findAll(); }
    @GetMapping("/suspicious") List<LedgerEntry> suspicious() { return ledger.findByTypeAndAmountGreaterThanEqualOrderByCreatedAtDesc("DEBIT", threshold); }
}

record RecipientRes(String fullName, UUID walletId) {}

/** Exact-email lookup only (no prefix search) + rate limit, so it can't be used to enumerate users. */
@RestController @RequestMapping("/api/recipients")
class RecipientController {
    final UserRepo users; final WalletRepo wallets; final RateLimiter rl;
    RecipientController(UserRepo u, WalletRepo w, RateLimiter rl) { users = u; wallets = w; this.rl = rl; }

    @GetMapping RecipientRes find(Authentication a, @RequestParam String email) {
        rl.check("recipient", a.getName(), 20, Duration.ofMinutes(1));
        return users.findByEmailIgnoreCase(email.trim())
            .flatMap(u -> wallets.findByUserId(u.id).stream().filter(w -> w.status.equals("ACTIVE")).findFirst()
                .map(w -> new RecipientRes(u.fullName, w.id)))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No active wallet found for that email"));
    }
}
