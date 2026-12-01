package com.bank;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.web.server.ResponseStatusException;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TransferServiceTest {
    WalletRepo wallets = mock(WalletRepo.class); UserRepo users = mock(UserRepo.class);
    IdemRepo idem = mock(IdemRepo.class); WalletService ws = mock(WalletService.class);
    TransferService svc = new TransferService(wallets, users, idem, ws, new SimpleMeterRegistry());

    Wallet wallet(UUID user, String bal) { Wallet w = new Wallet(); w.id = UUID.randomUUID(); w.userId = user; w.balance = new BigDecimal(bal); return w; }

    @Test void movesMoneyAtomically() {
        UUID u = UUID.randomUUID(); AppUser au = new AppUser(); au.kycStatus = "VERIFIED";
        when(users.findById(u)).thenReturn(Optional.of(au));
        Wallet a = wallet(u, "5000"), b = wallet(UUID.randomUUID(), "0");
        when(wallets.lockAll(any())).thenReturn(List.of(a, b));
        svc.transfer(u, a.id, b.id, new BigDecimal("1000"), "k1");
        assertEquals(0, new BigDecimal("4000").compareTo(a.balance));
        assertEquals(0, new BigDecimal("1000").compareTo(b.balance));
        verify(ws, times(2)).entry(anyString(), any(), anyString(), eq("TRANSFER"), any());
    }

    @Test void rejectsInsufficientFunds() {
        UUID u = UUID.randomUUID(); AppUser au = new AppUser(); au.kycStatus = "VERIFIED";
        when(users.findById(u)).thenReturn(Optional.of(au));
        Wallet a = wallet(u, "10"), b = wallet(UUID.randomUUID(), "0");
        when(wallets.lockAll(any())).thenReturn(List.of(a, b));
        assertThrows(ResponseStatusException.class, () -> svc.transfer(u, a.id, b.id, new BigDecimal("1000"), null));
    }
}
