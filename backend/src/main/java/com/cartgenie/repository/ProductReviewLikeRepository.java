package com.cartgenie.repository;

import com.cartgenie.entity.ProductReviewLike;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductReviewLikeRepository extends JpaRepository<ProductReviewLike, UUID> {

    Optional<ProductReviewLike> findByReviewIdAndUserId(UUID reviewId, UUID userId);

    long countByReviewId(UUID reviewId);

    @Query("""
            select l.review.id, count(l)
            from ProductReviewLike l
            where l.review.id in :reviewIds
            group by l.review.id
            """)
    List<Object[]> countByReviewIds(@Param("reviewIds") Collection<UUID> reviewIds);
}
