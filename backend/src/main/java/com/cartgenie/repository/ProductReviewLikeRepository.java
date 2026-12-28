package com.cartgenie.repository;

import com.cartgenie.entity.ProductReviewLike;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Reads and saves review likes. */
public interface ProductReviewLikeRepository extends JpaRepository<ProductReviewLike, UUID> {

    /**
     * Finds a user's like on a review.
     *
     * @param reviewId review id
     * @param userId user id
     * @return the like, or empty
     */
    Optional<ProductReviewLike> findByReviewIdAndUserId(UUID reviewId, UUID userId);

    /**
     * Counts the likes on one review.
     *
     * @param reviewId review id
     * @return the number of likes
     */
    long countByReviewId(UUID reviewId);

    /**
     * Counts the likes on several reviews in one query. Reviews without likes are not returned.
     *
     * @param reviewIds review ids
     * @return rows holding the review id and then the like count
     */
    @Query("""
            select l.review.id, count(l)
            from ProductReviewLike l
            where l.review.id in :reviewIds
            group by l.review.id
            """)
    List<Object[]> countByReviewIds(@Param("reviewIds") Collection<UUID> reviewIds);
}
