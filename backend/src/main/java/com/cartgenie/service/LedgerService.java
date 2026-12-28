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

/**
 * The only place that moves money. Each transfer updates two balances and writes one ledger entry.
 */
@Service
public class LedgerService {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    public LedgerService(AccountRepository accountRepository, LedgerEntryRepository ledgerEntryRepository) {
        this.accountRepository = accountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    /**
     * Moves money between two accounts. It joins the caller's transaction, so the transfer rolls
     * back if the rest of that work fails.
     *
     * @param fromAccountId account to take from
     * @param toAccountId account to pay into
     * @param amountCents amount in cents, greater than zero
     * @param reason why the money moves
     * @param order related order, or null
     * @return the saved ledger entry
     * @throws BadRequestException if the amount is not positive or both accounts are the same
     * @throws NotFoundException if either account does not exist
     * @throws InsufficientBalanceException if the paying account does not hold enough
     * @throws ArithmeticException if the receiving balance would overflow
     */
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

        // Always lock the lower id first. Two transfers between the same accounts in opposite
        // directions would otherwise deadlock.
        UUID firstId = fromAccountId.compareTo(toAccountId) < 0 ? fromAccountId : toAccountId;
        UUID secondId = firstId.equals(fromAccountId) ? toAccountId : fromAccountId;
        Account first = accountRepository.findByIdForUpdate(firstId)
                .orElseThrow(() -> new NotFoundException("Account not found"));
        Account second = accountRepository.findByIdForUpdate(secondId)
                .orElseThrow(() -> new NotFoundException("Account not found"));
        Account from = first.getId().equals(fromAccountId) ? first : second;
        Account to = first.getId().equals(toAccountId) ? first : second;

        // Check only after locking, so another transfer cannot spend the same money.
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
