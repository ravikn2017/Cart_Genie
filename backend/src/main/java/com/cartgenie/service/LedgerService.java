package com.cartgenie.service;

import com.cartgenie.entity.Account;
import com.cartgenie.entity.LedgerEntry;
import com.cartgenie.entity.LedgerReason;
import com.cartgenie.entity.Order;
import com.cartgenie.exception.BadRequestException;
import com.cartgenie.exception.InsufficientBalanceException;
import com.cartgenie.exception.NotFoundException;
import com.cartgenie.repository.AccountRepository;
import com.cartgenie.repository.LedgerEntryRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LedgerService {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public LedgerService(AccountRepository accountRepository, LedgerEntryRepository ledgerEntryRepository) {
        this.accountRepository = accountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    @Transactional
    public LedgerEntry transfer(
            UUID fromAccountId,
            UUID toAccountId,
            long amountCents,
            LedgerReason reason,
            Order order
    ) {
        if (amountCents <= 0) {
            throw new BadRequestException("Amount must be positive");
        }
        if (fromAccountId.equals(toAccountId)) {
            throw new BadRequestException("Accounts must differ");
        }

        UUID firstId = fromAccountId.compareTo(toAccountId) < 0 ? fromAccountId : toAccountId;
        UUID secondId = firstId.equals(fromAccountId) ? toAccountId : fromAccountId;
        Account first = accountRepository.findByIdForUpdate(firstId)
                .orElseThrow(() -> new NotFoundException("Account not found"));
        Account second = accountRepository.findByIdForUpdate(secondId)
                .orElseThrow(() -> new NotFoundException("Account not found"));
        Account from = first.getId().equals(fromAccountId) ? first : second;
        Account to = first.getId().equals(toAccountId) ? first : second;

        if (from.getBalanceCents() < amountCents) {
            throw new InsufficientBalanceException();
        }

        from.setBalanceCents(Math.subtractExact(from.getBalanceCents(), amountCents));
        to.setBalanceCents(Math.addExact(to.getBalanceCents(), amountCents));
        accountRepository.save(from);
        accountRepository.save(to);

        LedgerEntry entry = new LedgerEntry();
        entry.setFromAccount(from);
        entry.setToAccount(to);
        entry.setAmountCents(amountCents);
        entry.setReason(reason);
        entry.setOrder(order);
        return ledgerEntryRepository.save(entry);
    }
}
