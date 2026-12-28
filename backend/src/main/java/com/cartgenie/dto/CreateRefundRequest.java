package com.cartgenie.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Request to refund an order. Leave out both {@code orderItemId} and {@code amountCents} for a full
 * refund, or send both for a partial refund of one line.
 *
 * @param reason why the refund is needed, 20 to 2000 characters
 * @param orderItemId line to refund in part, or null
 * @param amountCents amount to return for that line in cents, or null
 */
public record CreateRefundRequest(
        @NotBlank(message = "Reason is required")
        @Size(min = 20, max = 2000, message = "Reason must be between 20 and 2000 characters")
        String reason,
        UUID orderItemId,
        @Min(value = 1, message = "Amount must be greater than zero")
        Long amountCents
) {
}
