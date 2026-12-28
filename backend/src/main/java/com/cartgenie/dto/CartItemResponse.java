package com.cartgenie.dto;

import java.util.UUID;

/**
 * One line of the cart.
 *
 * @param id cart line id
 * @param inventoryId product id
 * @param sku product SKU
 * @param name product name
 * @param priceCents current catalog price of one unit, in cents
 * @param quantity units in the cart
 */
public record CartItemResponse(
        UUID id,
        UUID inventoryId,
        String sku,
        String name,
        long priceCents,
        int quantity
) {
}
