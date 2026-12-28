package com.cartgenie.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * Request to add a product to the cart.
 *
 * @param inventoryId product id
 * @param quantity units to add to any already in the cart
 */
public record AddCartItemRequest(
        @NotNull(message = "Inventory item is required")
        UUID inventoryId,
        @NotNull(message = "Quantity is required")
        @Min(value = 1, message = "Quantity must be at least 1")
        Integer quantity
) {
}
