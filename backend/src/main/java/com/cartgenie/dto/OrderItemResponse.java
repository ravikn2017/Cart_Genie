package com.cartgenie.dto;

import java.util.UUID;

public record OrderItemResponse(
        UUID id,
        UUID inventoryId,
        String sku,
        String name,
        int quantity,
        long unitPriceCents
) {
}
