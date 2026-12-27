package com.cartgenie.dto;

import com.cartgenie.entity.ProductReview;
import java.time.Instant;
import java.util.UUID;

public record ProductReviewResponse(
        UUID id,
        UUID userId,
        UUID inventoryId,
        int rating,
        String comment,
        long likeCount,
        Instant createdAt
) {

    public static ProductReviewResponse from(ProductReview review, long likeCount) {
        return new ProductReviewResponse(
                review.getId(),
                review.getUser().getId(),
                review.getInventoryItem().getId(),
                review.getRating(),
                review.getComment(),
                likeCount,
                review.getCreatedAt()
        );
    }
}
