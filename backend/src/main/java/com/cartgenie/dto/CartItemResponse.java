package com.cartgenie.dto;

import java.util.UUID;

public record CartItemResponse(
        UUID id,
        UUID inventoryId,
        String sku,
        String name,
        long priceCents,
        int quantity
) {
}
