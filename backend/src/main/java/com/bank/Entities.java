package com.bank;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity @Table(name = "users") @Data @NoArgsConstructor
class AppUser {
    @Id @GeneratedValue UUID id;
    @Column(unique = true, nullable = false) String email;
    String passwordHash, fullName;
    String kycStatus = "PENDING";   // PENDING | VERIFIED
    String role = "USER";           // USER | ADMIN
    Instant createdAt = Instant.now();
}

@Entity @Data @NoArgsConstructor
class Wallet {
    @Id @GeneratedValue UUID id;
    UUID userId;
    @Column(precision = 19, scale = 2) BigDecimal balance = BigDecimal.ZERO;
    String status = "ACTIVE";       // ACTIVE | FROZEN
}

@Entity @Data @NoArgsConstructor
@Table(indexes = @Index(columnList = "walletId"))
class LedgerEntry {
    @Id @GeneratedValue UUID id;
    String txRef, type, kind;       // type: DEBIT|CREDIT, kind: TRANSFER|TOPUP|WITHDRAWAL
    UUID walletId;
    @Column(precision = 19, scale = 2) BigDecimal amount;
    Instant createdAt = Instant.now();
}

@Entity @Data @NoArgsConstructor
class IdempotencyRecord {
    @Id String key;
    UUID userId;
    String txRef;
}

@Entity @Data @NoArgsConstructor
class OutboxEvent {
    @Id @GeneratedValue UUID id;
    String type;
    @Column(columnDefinition = "text") String payload;
    boolean published;
    Instant createdAt = Instant.now();
}

@Entity @Data @NoArgsConstructor
class RecurringPayment {
    @Id @GeneratedValue UUID id;
    UUID userId, fromWalletId, toWalletId;
    BigDecimal amount;
    int intervalDays;
    Instant nextRun;
    boolean active = true;
}
