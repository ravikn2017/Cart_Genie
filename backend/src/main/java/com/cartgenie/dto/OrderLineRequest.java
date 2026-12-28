package com.cartgenie.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * One product to order.
 *
 * @param inventoryId product id
 * @param quantity units to order
 */
public record OrderLineRequest(
        @NotNull(message = "Inventory item is required")
        UUID inventoryId,
        @Min(value = 1, message = "Quantity must be at least 1")
        int quantity
) {
}
