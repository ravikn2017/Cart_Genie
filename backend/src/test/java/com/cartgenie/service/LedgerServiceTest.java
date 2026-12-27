package com.cartgenie.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cartgenie.entity.Account;
import com.cartgenie.entity.LedgerReason;
import com.cartgenie.exception.BadRequestException;
import com.cartgenie.exception.InsufficientBalanceException;
import com.cartgenie.repository.AccountRepository;
import com.cartgenie.repository.LedgerEntryRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class LedgerServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private LedgerEntryRepository ledgerEntryRepository;

    private LedgerService ledgerService;
    private Account from;
    private Account to;

    @BeforeEach
    void setUp() {
        ledgerService = new LedgerService(accountRepository, ledgerEntryRepository);
        from = account(1_000);
        to = account(0);
    }

    @Test
    void transferMovesTheFullBalanceAndWritesOneLedgerRow() {
        stubAccounts();

        ledgerService.transfer(from.getId(), to.getId(), 1_000, LedgerReason.PAYMENT, null);

        assertEquals(0, from.getBalanceCents());
        assertEquals(1_000, to.getBalanceCents());
        verify(accountRepository).save(from);
        verify(accountRepository).save(to);
        verify(ledgerEntryRepository).save(any());
    }

    @Test
    void transferRejectsAnAmountTheSourceCannotCover() {
        stubAccounts();

        assertThrows(
                InsufficientBalanceException.class,
                () -> ledgerService.transfer(from.getId(), to.getId(), 1_001, LedgerReason.PAYMENT, null)
        );

        assertEquals(1_000, from.getBalanceCents());
        assertEquals(0, to.getBalanceCents());
        verify(accountRepository, never()).save(any());
        verify(ledgerEntryRepository, never()).save(any());
    }

    @Test
    void transferRejectsANonPositiveAmount() {
        assertThrows(
                BadRequestException.class,
                () -> ledgerService.transfer(from.getId(), to.getId(), 0, LedgerReason.SEED, null)
        );
        verify(accountRepository, never()).findByIdForUpdate(any());
    }

    @Test
    void transferRejectsTheSameAccountOnBothSides() {
        assertThrows(
                BadRequestException.class,
                () -> ledgerService.transfer(from.getId(), from.getId(), 100, LedgerReason.REFUND, null)
        );
        verify(accountRepository, never()).findByIdForUpdate(any());
    }

    private void stubAccounts() {
        when(accountRepository.findByIdForUpdate(from.getId())).thenReturn(Optional.of(from));
        when(accountRepository.findByIdForUpdate(to.getId())).thenReturn(Optional.of(to));
    }

    private Account account(long balanceCents) {
        Account account = new Account();
        account.setId(UUID.randomUUID());
        account.setBalanceCents(balanceCents);
        return account;
    }
}
