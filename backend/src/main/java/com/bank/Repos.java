package com.bank;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.*;

interface UserRepo extends JpaRepository<AppUser, UUID> { Optional<AppUser> findByEmail(String e);
    Optional<AppUser> findByEmailIgnoreCase(String e); }

interface WalletRepo extends JpaRepository<Wallet, UUID> {
    List<Wallet> findByUserId(UUID userId);
    /** Pessimistic row locks, always acquired in id order to avoid deadlocks. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from Wallet w where w.id in :ids order by w.id")
    List<Wallet> lockAll(@Param("ids") Collection<UUID> ids);
}

interface LedgerRepo extends JpaRepository<LedgerEntry, UUID> {
    List<LedgerEntry> findByWalletIdOrderByCreatedAtDesc(UUID walletId);
    List<LedgerEntry> findByTypeAndAmountGreaterThanEqualOrderByCreatedAtDesc(String type, BigDecimal min);
}

interface IdemRepo extends JpaRepository<IdempotencyRecord, String> {}
interface OutboxRepo extends JpaRepository<OutboxEvent, UUID> { List<OutboxEvent> findTop50ByPublishedFalseOrderByCreatedAt(); }
interface RecurringRepo extends JpaRepository<RecurringPayment, UUID> {
    List<RecurringPayment> findByActiveTrueAndNextRunBefore(Instant t);
    List<RecurringPayment> findByUserId(UUID u);
}
