package com.cartgenie.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cartgenie.config.ShopDefaults;
import com.cartgenie.dto.AccountResponse;
import com.cartgenie.entity.Account;
import com.cartgenie.entity.AccountKind;
import com.cartgenie.entity.LedgerReason;
import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import com.cartgenie.exception.BadRequestException;
import com.cartgenie.exception.ForbiddenException;
import com.cartgenie.exception.InsufficientBalanceException;
import com.cartgenie.repository.AccountRepository;
import com.cartgenie.repository.LedgerEntryRepository;
import com.cartgenie.security.CartGenieUserDetails;
import com.cartgenie.security.CurrentUser;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class AccountServiceTest {

    @Mock
    private AccountRepository accountRepository;

    @Mock
    private LedgerEntryRepository ledgerEntryRepository;

    @Mock
    private LedgerService ledgerService;

    @Mock
    private AuditService auditService;

    @Mock
    private CurrentUser currentUser;

    private AccountService accountService;
    private User actor;
    private Account customer;
    private Account openingFloat;

    @BeforeEach
    void setUp() {
        accountService = new AccountService(
                accountRepository,
                ledgerEntryRepository,
                ledgerService,
                auditService,
                currentUser
        );
        actor = user();
        customer = customerAccount(actor, 50_000);
        openingFloat = floatAccount(100_000);
        lenient().when(currentUser.requireUser()).thenReturn(actor);
        lenient().when(currentUser.requireDetails()).thenReturn(new CartGenieUserDetails(
                actor.getId(),
                actor.getEmail(),
                "hash",
                actor.getName(),
                actor.getRole()
        ));
        lenient().when(accountRepository.findByUserId(actor.getId())).thenReturn(Optional.of(customer));
    }

    @Test
    void addFundsMovesMoneyFromTheOpeningFloatAndWritesAudit() {
        when(accountRepository.findByCode(ShopDefaults.OPENING_FLOAT)).thenReturn(Optional.of(openingFloat));
        when(ledgerService.transfer(
                openingFloat.getId(),
                customer.getId(),
                2_500L,
                LedgerReason.TOP_UP,
                null
        )).thenAnswer(invocation -> {
            customer.setBalanceCents(52_500);
            openingFloat.setBalanceCents(97_500);
            return null;
        });

        AccountResponse response = accountService.addFunds(2_500L);

        assertEquals(52_500, response.balanceCents());
        verify(ledgerService).transfer(
                openingFloat.getId(),
                customer.getId(),
                2_500L,
                LedgerReason.TOP_UP,
                null
        );
        verify(auditService).record(
                eq(actor),
                eq(Role.CUSTOMER),
                eq(AuditService.FUNDS_ADDED),
                eq("ACCOUNT"),
                eq(customer.getId()),
                eq("amountCents=2500")
        );
    }

    @Test
    void addFundsRejectsAMissingOrNonPositiveAmount() {
        assertThrows(BadRequestException.class, () -> accountService.addFunds(null));
        assertThrows(BadRequestException.class, () -> accountService.addFunds(0L));
        assertThrows(BadRequestException.class, () -> accountService.addFunds(-1L));
        verify(ledgerService, never()).transfer(any(), any(), anyLong(), any(), any());
        verify(auditService, never()).record(any(), any(), any(), any(), any(), any());
    }

    @Test
    void addFundsLeavesBalancesUnchangedWhenTheFloatCannotCoverTheAmount() {
        when(accountRepository.findByCode(ShopDefaults.OPENING_FLOAT)).thenReturn(Optional.of(openingFloat));
        when(ledgerService.transfer(
                openingFloat.getId(),
                customer.getId(),
                2_500L,
                LedgerReason.TOP_UP,
                null
        )).thenThrow(new InsufficientBalanceException());

        assertThrows(InsufficientBalanceException.class, () -> accountService.addFunds(2_500L));
        verify(auditService, never()).record(any(), any(), any(), any(), any(), any());
        assertEquals(50_000, customer.getBalanceCents());
        assertEquals(100_000, openingFloat.getBalanceCents());
    }

    @Test
    void listLedgerRejectsACustomer() {
        assertThrows(ForbiddenException.class, () -> accountService.listLedger());
        verify(ledgerEntryRepository, never()).findAllFetchedOrderByCreatedAtDesc();
    }

    private User user() {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail("ada@cartgenie.local");
        user.setName("Ada");
        user.setRole(Role.CUSTOMER);
        return user;
    }

    private Account customerAccount(User user, long balanceCents) {
        Account account = new Account();
        account.setId(UUID.randomUUID());
        account.setKind(AccountKind.CUSTOMER);
        account.setName(user.getName());
        account.setUser(user);
        account.setBalanceCents(balanceCents);
        return account;
    }

    private Account floatAccount(long balanceCents) {
        Account account = new Account();
        account.setId(UUID.randomUUID());
        account.setKind(AccountKind.PLATFORM);
        account.setCode(ShopDefaults.OPENING_FLOAT);
        account.setName("Opening float");
        account.setBalanceCents(balanceCents);
        return account;
    }
}
