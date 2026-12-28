package com.cartgenie.dto;

import com.cartgenie.entity.InventoryItem;
import java.util.UUID;

/**
 * A product with its review totals.
 *
 * @param id product id
 * @param sku product SKU
 * @param name product name
 * @param description description, or null
 * @param brand brand, or null
 * @param category category, or null
 * @param imageUrl image address, or null
 * @param priceCents price in cents
 * @param stockQuantity units available
 * @param reviewCount number of reviews
 * @param averageRating average rating to one decimal, or null when there are no reviews
 */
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

    /**
     * Builds the response from a product.
     *
     * @param item product to convert
     * @param reviewCount number of reviews
     * @param averageRating rounded average rating, or null
     * @return the response
     */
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
