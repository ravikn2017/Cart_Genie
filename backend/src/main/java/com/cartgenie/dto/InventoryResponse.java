package com.cartgenie.dto;

import com.cartgenie.entity.InventoryItem;
import java.util.UUID;

public record InventoryResponse(
        UUID id,
        String sku,
        String name,
        String description,
        String brand,
        String category,
        String imageUrl,
        long priceCents,
        int stockQuantity,
        long reviewCount,
        Double averageRating
) {

    public static InventoryResponse from(InventoryItem item, long reviewCount, Double averageRating) {
        return new InventoryResponse(
                item.getId(),
                item.getSku(),
                item.getName(),
                item.getDescription(),
                item.getBrand(),
                item.getCategory(),
                item.getImageUrl(),
                item.getPriceCents(),
                item.getStockQuantity(),
                reviewCount,
                averageRating
        );
    }
}
