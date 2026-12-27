package com.cartgenie.dto;

import com.cartgenie.entity.LedgerEntry;
import com.cartgenie.entity.LedgerReason;
import java.time.Instant;
import java.util.UUID;

public record LedgerEntryResponse(
        UUID id,
        UUID fromAccountId,
        UUID toAccountId,
        long amountCents,
        LedgerReason reason,
        UUID orderId,
        Instant createdAt
) {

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
