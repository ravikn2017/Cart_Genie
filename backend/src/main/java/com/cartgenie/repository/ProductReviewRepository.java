package com.cartgenie.repository;

import com.cartgenie.dto.ReviewStats;
import com.cartgenie.entity.ProductReview;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Reads and saves product reviews. */
public interface ProductReviewRepository extends JpaRepository<ProductReview, UUID> {

    /**
     * Lists the reviews of a product.
     *
     * @param inventoryItemId product id
     * @return the reviews, in no fixed order
     */
    List<ProductReview> findByInventoryItemId(UUID inventoryItemId);

    /**
     * Lists the reviews of a product, newest first.
     *
     * @param inventoryItemId product id
     * @return the reviews
     */
    List<ProductReview> findByInventoryItemIdOrderByCreatedAtDesc(UUID inventoryItemId);

    /**
     * Finds a user's review of a product.
     *
     * @param userId user id
     * @param inventoryItemId product id
     * @return the review, or empty
     */
    Optional<ProductReview> findByUserIdAndInventoryItemId(UUID userId, UUID inventoryItemId);

    /**
     * Returns the review count and average rating of every reviewed product. Products without
     * reviews are not returned.
     *
     * @return one row per reviewed product
     */
    @Query("""
            select new com.cartgenie.dto.ReviewStats(r.inventoryItem.id, count(r), avg(r.rating))
            from ProductReview r
            group by r.inventoryItem.id
            """)
    List<ReviewStats> summarizeAll();

    /**
     * Returns the review count and average rating of one product.
     *
     * @param inventoryId product id
     * @return the totals, or empty when the product has no reviews
     */
    @Query("""
            select new com.cartgenie.dto.ReviewStats(r.inventoryItem.id, count(r), avg(r.rating))
            from ProductReview r
            where r.inventoryItem.id = :inventoryId
            group by r.inventoryItem.id
            """)
    Optional<ReviewStats> summarize(@Param("inventoryId") UUID inventoryId);
}
