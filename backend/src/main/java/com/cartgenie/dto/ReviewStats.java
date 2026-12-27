package com.cartgenie.dto;

import java.util.UUID;

public record ReviewStats(
        UUID inventoryId,
        Long reviewCount,
        Double averageRating
) {
}
