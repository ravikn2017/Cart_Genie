package com.cartgenie.dto;

import com.cartgenie.entity.ProductReview;
import java.time.Instant;
import java.util.UUID;

/**
 * A product review.
 *
 * @param id review id
 * @param userId reviewer id
 * @param inventoryId product id
 * @param rating rating from 1 to 5
 * @param comment review text, or null
 * @param likeCount number of likes
 * @param createdAt when it was written
 */
public record ProductReviewResponse(
        UUID id,
        UUID userId,
        UUID inventoryId,
        int rating,
        String comment,
        long likeCount,
        Instant createdAt
) {

    /**
     * Builds the response from a review.
     *
     * @param review review to convert
     * @param likeCount number of likes
     * @return the response
     */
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
