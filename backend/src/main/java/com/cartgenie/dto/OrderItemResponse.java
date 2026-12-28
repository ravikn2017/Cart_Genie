package com.cartgenie.dto;

import java.util.UUID;

/**
 * One line of an order.
 *
 * @param id order line id
 * @param inventoryId product id
 * @param sku current product SKU
 * @param name current product name
 * @param quantity units ordered
 * @param unitPriceCents price of one unit when the order was placed, in cents
 */
public record OrderItemResponse(
        UUID id,
        UUID inventoryId,
        String sku,
        String name,
        int quantity,
        long unitPriceCents
) {
}
