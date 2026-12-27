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

    @Transactional(readOnly = true)
    public AccountResponse getMine() {
        return AccountResponse.from(requireOwnAccount());
    }

    @Transactional(readOnly = true)
    public List<LedgerEntryResponse> getMyLedger() {
        Account account = requireOwnAccount();
        return ledgerEntryRepository
                .findByFromAccountIdOrToAccountIdOrderByCreatedAtDesc(account.getId(), account.getId())
                .stream()
                .map(LedgerEntryResponse::from)
                .toList();
    }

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

    @Transactional(readOnly = true)
    public List<AccountResponse> listAll() {
        if (currentUser.requireDetails().getRole() != Role.ADMIN) {
            throw new ForbiddenException("Admin role required");
        }
        return accountRepository.findAllByOrderByKindAscNameAsc().stream()
                .map(AccountResponse::from)
                .toList();
    }

    private Account requireOwnAccount() {
        User actor = currentUser.requireUser();
        return accountRepository.findByUserId(actor.getId())
                .orElseThrow(() -> new NotFoundException("Account not found"));
    }
}
