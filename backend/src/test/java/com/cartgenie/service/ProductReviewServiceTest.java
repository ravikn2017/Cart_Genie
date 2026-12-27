package com.cartgenie.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.cartgenie.dto.ProductReviewResponse;
import com.cartgenie.entity.InventoryItem;
import com.cartgenie.entity.ProductReview;
import com.cartgenie.entity.ProductReviewLike;
import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import com.cartgenie.repository.InventoryItemRepository;
import com.cartgenie.repository.ProductReviewLikeRepository;
import com.cartgenie.repository.ProductReviewRepository;
import com.cartgenie.security.CurrentUser;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class ProductReviewServiceTest {

    @Mock
    private ProductReviewRepository productReviewRepository;

    @Mock
    private ProductReviewLikeRepository productReviewLikeRepository;

    @Mock
    private InventoryItemRepository inventoryItemRepository;

    @Mock
    private AuditService auditService;

    @Mock
    private CurrentUser currentUser;

    private ProductReviewService productReviewService;

    @BeforeEach
    void setUp() {
        productReviewService = new ProductReviewService(
                productReviewRepository,
                productReviewLikeRepository,
                inventoryItemRepository,
                auditService,
                currentUser
        );
    }

    @Test
    void likeOnceCountsAsOne() {
        User customer = user();
        ProductReview review = review(customer);
        when(currentUser.requireUser()).thenReturn(customer);
        when(productReviewRepository.findById(review.getId())).thenReturn(Optional.of(review));
        when(productReviewLikeRepository.findByReviewIdAndUserId(review.getId(), customer.getId()))
                .thenReturn(Optional.empty());
        when(productReviewLikeRepository.countByReviewId(review.getId())).thenReturn(1L);

        ProductReviewResponse response = productReviewService.like(review.getId());

        assertEquals(1, response.likeCount());
        verify(productReviewLikeRepository).save(ArgumentMatchers.any(ProductReviewLike.class));
    }

    @Test
    void likingAgainDoesNotAddASecondRow() {
        User customer = user();
        ProductReview review = review(customer);
        when(currentUser.requireUser()).thenReturn(customer);
        when(productReviewRepository.findById(review.getId())).thenReturn(Optional.of(review));
        when(productReviewLikeRepository.findByReviewIdAndUserId(review.getId(), customer.getId()))
                .thenReturn(Optional.of(new ProductReviewLike()));
        when(productReviewLikeRepository.countByReviewId(review.getId())).thenReturn(1L);

        ProductReviewResponse response = productReviewService.like(review.getId());

        assertEquals(1, response.likeCount());
        verify(productReviewLikeRepository, never()).save(ArgumentMatchers.any());
    }

    private ProductReview review(User author) {
        InventoryItem item = new InventoryItem();
        item.setId(UUID.randomUUID());
        ProductReview review = new ProductReview();
        review.setId(UUID.randomUUID());
        review.setUser(author);
        review.setInventoryItem(item);
        review.setRating(5);
        return review;
    }

    private User user() {
        User user = new User();
        user.setId(UUID.randomUUID());
        user.setEmail("ada@example.com");
        user.setName("Ada");
        user.setRole(Role.CUSTOMER);
        return user;
    }
}
