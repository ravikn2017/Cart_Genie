package com.cartgenie.dto;

import com.cartgenie.entity.LedgerEntry;
import com.cartgenie.entity.LedgerReason;
import java.time.Instant;
import java.util.UUID;

/**
 * One money transfer.
 *
 * @param id ledger entry id
 * @param fromAccountId account that paid
 * @param toAccountId account that received
 * @param amountCents amount in cents
 * @param reason why the money moved
 * @param orderId related order, or null for signup credit and top-ups
 * @param createdAt when it happened
 */
public record LedgerEntryResponse(
        UUID id,
        UUID fromAccountId,
        UUID toAccountId,
        long amountCents,
        LedgerReason reason,
        UUID orderId,
        Instant createdAt
) {

    /**
     * Builds the response from a ledger entry.
     *
     * @param entry entry to convert
     * @return the response
     */
    public static LedgerEntryResponse from(LedgerEntry entry) {
        UUID orderId = entry.getOrder() == null ? null : entry.getOrder().getId();
        return new LedgerEntryResponse(
                entry.getId(),
                entry.getFromAccount().getId(),
                entry.getToAccount().getId(),
                entry.getAmountCents(),
                entry.getReason(),
                orderId,
                entry.getCreatedAt()
        );
    }
}
