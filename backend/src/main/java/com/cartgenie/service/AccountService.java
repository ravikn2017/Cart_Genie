package com.cartgenie.service;

import com.cartgenie.config.ShopDefaults;
import com.cartgenie.dto.AccountResponse;
import com.cartgenie.dto.LedgerEntryResponse;
import com.cartgenie.entity.Account;
import com.cartgenie.entity.LedgerReason;
import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import com.cartgenie.exception.BadRequestException;
import com.cartgenie.exception.ForbiddenException;
import com.cartgenie.exception.NotFoundException;
import com.cartgenie.repository.AccountRepository;
import com.cartgenie.repository.LedgerEntryRepository;
import com.cartgenie.security.CurrentUser;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Reads balances and ledgers, and adds dummy funds to a wallet. */
@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;
    private final LedgerService ledgerService;
    private final AuditService auditService;
    private final CurrentUser currentUser;

    public AccountService(
            AccountRepository accountRepository,
            LedgerEntryRepository ledgerEntryRepository,
            LedgerService ledgerService,
            AuditService auditService,
            CurrentUser currentUser
    ) {
        this.accountRepository = accountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
        this.ledgerService = ledgerService;
        this.auditService = auditService;
        this.currentUser = currentUser;
    }

    /**
     * Returns the caller's account.
     *
     * @return the account and balance
     * @throws NotFoundException if the caller has no account
     */
    @Transactional(readOnly = true)
    public AccountResponse getMine() {
        return AccountResponse.from(requireOwnAccount());
    }

    /**
     * Returns the caller's transfers in both directions, newest first.
     *
     * @return the caller's ledger entries
     * @throws NotFoundException if the caller has no account
     */
    @Transactional(readOnly = true)
    public List<LedgerEntryResponse> getMyLedger() {
        Account account = requireOwnAccount();
        return ledgerEntryRepository
                .findByFromAccountIdOrToAccountIdOrderByCreatedAtDesc(account.getId(), account.getId())
                .stream()
                .map(LedgerEntryResponse::from)
                .toList();
    }

    /**
     * Moves dummy money from the opening float to the caller's wallet and writes an audit row.
     *
     * @param amountCents amount in cents
     * @return the account with its new balance
     * @throws BadRequestException if the amount is missing or not positive
     * @throws NotFoundException if the caller has no account
     * @throws com.cartgenie.exception.InsufficientBalanceException if the opening float has run out
     * @throws IllegalStateException if the opening float account was not seeded
     */
    @Transactional
    public AccountResponse addFunds(Long amountCents) {
        if (amountCents == null || amountCents <= 0) {
            throw new BadRequestException("Amount must be greater than zero");
        }

        User actor = currentUser.requireUser();
        Account customer = requireOwnAccount();
        Account openingFloat = accountRepository.findByCode(ShopDefaults.OPENING_FLOAT)
                .orElseThrow(() -> new IllegalStateException("Platform account OPENING_FLOAT is not seeded"));

        ledgerService.transfer(
                openingFloat.getId(),
                customer.getId(),
                amountCents,
                LedgerReason.TOP_UP,
                null
        );
        auditService.record(
                actor,
                currentUser.requireDetails().getRole(),
                AuditService.FUNDS_ADDED,
                "ACCOUNT",
                customer.getId(),
                "amountCents=" + amountCents
        );

        return AccountResponse.from(requireOwnAccount());
    }

    /**
     * Returns every platform and customer account.
     *
     * @return all accounts
     * @throws ForbiddenException if the caller is not an admin
     */
    @Transactional(readOnly = true)
    public List<AccountResponse> listAll() {
        if (currentUser.requireDetails().getRole() != Role.ADMIN) {
            throw new ForbiddenException("Admin role required");
        }
        return accountRepository.findAllByOrderByKindAscNameAsc().stream()
                .map(AccountResponse::from)
                .toList();
    }

    /**
     * Returns every transfer in the shop, newest first.
     *
     * @return all ledger entries
     * @throws ForbiddenException if the caller is not an admin
     */
    @Transactional(readOnly = true)
    public List<LedgerEntryResponse> listLedger() {
        if (currentUser.requireDetails().getRole() != Role.ADMIN) {
            throw new ForbiddenException("Admin role required");
        }
        return ledgerEntryRepository.findAllFetchedOrderByCreatedAtDesc().stream()
                .map(LedgerEntryResponse::from)
                .toList();
    }

    private Account requireOwnAccount() {
        User actor = currentUser.requireUser();
        return accountRepository.findByUserId(actor.getId())
                .orElseThrow(() -> new NotFoundException("Account not found"));
    }
}
