package com.cartgenie.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * Request to add dummy funds to the caller's wallet.
 *
 * @param amountCents amount in cents, greater than zero
 */
public record AddFundsRequest(
        @NotNull(message = "Amount is required")
        @Min(value = 1, message = "Amount must be greater than zero")
        Long amountCents
) {
}
