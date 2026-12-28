package com.cartgenie.dto;

import java.util.UUID;

/**
 * Review totals for one product, filled directly by a repository query.
 *
 * @param inventoryId product id
 * @param reviewCount number of reviews
 * @param averageRating average rating before rounding
 */
public record ReviewStats(
        UUID inventoryId,
        Long reviewCount,
        Double averageRating
) {
}
