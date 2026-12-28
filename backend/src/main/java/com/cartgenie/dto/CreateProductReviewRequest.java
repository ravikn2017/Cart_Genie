package com.cartgenie.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/**
 * Request to review a product.
 *
 * @param inventoryId product id
 * @param rating whole number from 1 to 5
 * @param comment optional text
 */
public record CreateProductReviewRequest(
        @NotNull(message = "Inventory item is required")
        UUID inventoryId,
        @Min(value = 1, message = "Rating must be between 1 and 5")
        @Max(value = 5, message = "Rating must be between 1 and 5")
        int rating,
        @Size(max = 2000, message = "Comment is too long")
        String comment
) {
}
