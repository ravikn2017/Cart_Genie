package com.cartgenie.service;

import com.cartgenie.dto.CreateProductReviewRequest;
import com.cartgenie.dto.ProductReviewResponse;
import com.cartgenie.entity.InventoryItem;
import com.cartgenie.entity.ProductReview;
import com.cartgenie.entity.ProductReviewLike;
import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import com.cartgenie.exception.DuplicateReviewException;
import com.cartgenie.exception.ForbiddenException;
import com.cartgenie.exception.NotFoundException;
import com.cartgenie.repository.InventoryItemRepository;
import com.cartgenie.repository.ProductReviewLikeRepository;
import com.cartgenie.repository.ProductReviewRepository;
import com.cartgenie.security.CurrentUser;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manages product reviews and their likes. */
@Service
public class ProductReviewService {

    private final ProductReviewRepository productReviewRepository;
    private final ProductReviewLikeRepository productReviewLikeRepository;
    private final InventoryItemRepository inventoryItemRepository;
    private final AuditService auditService;
    private final CurrentUser currentUser;

    public ProductReviewService(
            ProductReviewRepository productReviewRepository,
            ProductReviewLikeRepository productReviewLikeRepository,
            InventoryItemRepository inventoryItemRepository,
            AuditService auditService,
            CurrentUser currentUser
    ) {
        this.productReviewRepository = productReviewRepository;
        this.productReviewLikeRepository = productReviewLikeRepository;
        this.inventoryItemRepository = inventoryItemRepository;
        this.auditService = auditService;
        this.currentUser = currentUser;
    }

    /**
     * Adds the caller's review of a product and writes an audit row. A blank comment is stored as
     * null. The caller does not need to have bought the product.
     *
     * @param request product, rating and optional comment
     * @return the new review
     * @throws NotFoundException if the product does not exist
     * @throws DuplicateReviewException if the caller already reviewed it
     */
    @Transactional
    public ProductReviewResponse create(CreateProductReviewRequest request) {
        User actor = currentUser.requireUser();
        InventoryItem item = inventoryItemRepository.findById(request.inventoryId())
                .orElseThrow(() -> new NotFoundException("Inventory item not found"));
        if (productReviewRepository.findByUserIdAndInventoryItemId(actor.getId(), item.getId()).isPresent()) {
            throw new DuplicateReviewException();
        }

        ProductReview review = new ProductReview();
        review.setUser(actor);
        review.setInventoryItem(item);
        review.setRating(request.rating());
        String comment = request.comment() == null ? null : request.comment().trim();
        review.setComment(comment == null || comment.isEmpty() ? null : comment);
        review = productReviewRepository.save(review);

        auditService.record(
                actor,
                actingRole(),
                AuditService.REVIEW_CREATED,
                "PRODUCT_REVIEW",
                review.getId(),
                "rating=" + review.getRating()
        );
        return ProductReviewResponse.from(review, 0);
    }

    /**
     * Returns the reviews of a product, newest first.
     *
     * @param inventoryId product id
     * @return the reviews with their like counts
     * @throws NotFoundException if the product does not exist
     */
    @Transactional(readOnly = true)
    public List<ProductReviewResponse> listForInventory(UUID inventoryId) {
        if (!inventoryItemRepository.existsById(inventoryId)) {
            throw new NotFoundException("Inventory item not found");
        }
        List<ProductReview> reviews = productReviewRepository.findByInventoryItemIdOrderByCreatedAtDesc(inventoryId);
        Map<UUID, Long> likeCounts = likeCounts(reviews);
        return reviews.stream()
                .map(review -> ProductReviewResponse.from(review, likeCounts.getOrDefault(review.getId(), 0L)))
                .toList();
    }

    /**
     * Likes a review. Liking it again changes nothing.
     *
     * @param reviewId review id
     * @return the review with its current like count
     * @throws NotFoundException if the review does not exist
     */
    @Transactional
    public ProductReviewResponse like(UUID reviewId) {
        User actor = currentUser.requireUser();
        ProductReview review = productReviewRepository.findById(reviewId)
                .orElseThrow(() -> new NotFoundException("Review not found"));
        if (productReviewLikeRepository.findByReviewIdAndUserId(reviewId, actor.getId()).isEmpty()) {
            ProductReviewLike like = new ProductReviewLike();
            like.setReview(review);
            like.setUser(actor);
            productReviewLikeRepository.save(like);
        }
        return ProductReviewResponse.from(review, productReviewLikeRepository.countByReviewId(reviewId));
    }

    /**
     * Removes the caller's like. Nothing happens if there was none.
     *
     * @param reviewId review id
     * @throws NotFoundException if the review does not exist
     */
    @Transactional
    public void unlike(UUID reviewId) {
        User actor = currentUser.requireUser();
        if (!productReviewRepository.existsById(reviewId)) {
            throw new NotFoundException("Review not found");
        }
        productReviewLikeRepository.findByReviewIdAndUserId(reviewId, actor.getId())
                .ifPresent(productReviewLikeRepository::delete);
    }

    /**
     * Deletes a review and writes an audit row. The database deletes its likes too.
     *
     * @param reviewId review id
     * @throws ForbiddenException if the caller is not an admin
     * @throws NotFoundException if the review does not exist
     */
    @Transactional
    public void delete(UUID reviewId) {
        User actor = currentUser.requireUser();
        if (actingRole() != Role.ADMIN) {
            throw new ForbiddenException("Admin role required");
        }
        ProductReview review = productReviewRepository.findById(reviewId)
                .orElseThrow(() -> new NotFoundException("Review not found"));
        int rating = review.getRating();
        productReviewRepository.delete(review);
        auditService.record(
                actor,
                actingRole(),
                AuditService.REVIEW_DELETED,
                "PRODUCT_REVIEW",
                reviewId,
                "rating=" + rating
        );
    }

    /** Counts likes for the whole list in one query, instead of one query per review. */
    private Map<UUID, Long> likeCounts(List<ProductReview> reviews) {
        if (reviews.isEmpty()) {
            return Map.of();
        }
        List<UUID> reviewIds = reviews.stream().map(ProductReview::getId).toList();
        Map<UUID, Long> counts = new HashMap<>();
        for (Object[] row : productReviewLikeRepository.countByReviewIds(reviewIds)) {
            counts.put((UUID) row[0], ((Number) row[1]).longValue());
        }
        return counts;
    }

    private Role actingRole() {
        return currentUser.requireDetails().getRole();
    }
}
