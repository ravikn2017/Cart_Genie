package com.cartgenie.repository;

import com.cartgenie.dto.ReviewStats;
import com.cartgenie.entity.ProductReview;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductReviewRepository extends JpaRepository<ProductReview, UUID> {

    List<ProductReview> findByInventoryItemId(UUID inventoryItemId);

    List<ProductReview> findByInventoryItemIdOrderByCreatedAtDesc(UUID inventoryItemId);

    Optional<ProductReview> findByUserIdAndInventoryItemId(UUID userId, UUID inventoryItemId);

    @Query("""
            select new com.cartgenie.dto.ReviewStats(r.inventoryItem.id, count(r), avg(r.rating))
            from ProductReview r
            group by r.inventoryItem.id
            """)
    List<ReviewStats> summarizeAll();

    @Query("""
            select new com.cartgenie.dto.ReviewStats(r.inventoryItem.id, count(r), avg(r.rating))
            from ProductReview r
            where r.inventoryItem.id = :inventoryId
            group by r.inventoryItem.id
            """)
    Optional<ReviewStats> summarize(@Param("inventoryId") UUID inventoryId);
}
