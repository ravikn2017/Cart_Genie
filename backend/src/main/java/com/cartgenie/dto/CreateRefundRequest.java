package com.cartgenie.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;

public record CreateRefundRequest(
        @NotBlank(message = "Reason is required")
        @Size(min = 20, max = 2000, message = "Reason must be between 20 and 2000 characters")
        String reason,
        UUID orderItemId,
        @Min(value = 1, message = "Amount must be greater than zero")
        Long amountCents
) {
}
