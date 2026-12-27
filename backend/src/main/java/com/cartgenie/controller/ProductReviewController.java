package com.cartgenie.controller;

import com.cartgenie.dto.CreateProductReviewRequest;
import com.cartgenie.dto.ProductReviewResponse;
import com.cartgenie.service.ProductReviewService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@Tag(name = "Product reviews")
public class ProductReviewController {

    private final ProductReviewService productReviewService;

    public ProductReviewController(ProductReviewService productReviewService) {
        this.productReviewService = productReviewService;
    }

    @PostMapping("/api/v1/product-reviews")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Write one review per customer per product")
    public ResponseEntity<ProductReviewResponse> create(@Valid @RequestBody CreateProductReviewRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(productReviewService.create(request));
    }

    @GetMapping("/api/v1/inventory/{id}/product-reviews")
    @SecurityRequirements
    @Operation(summary = "List reviews for a product")
    public List<ProductReviewResponse> list(@PathVariable UUID id) {
        return productReviewService.listForInventory(id);
    }

    @PostMapping("/api/v1/product-reviews/{id}/likes")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Like a review. Customer only")
    public ProductReviewResponse like(@PathVariable UUID id) {
        return productReviewService.like(id);
    }

    @DeleteMapping("/api/v1/product-reviews/{id}/likes")
    @PreAuthorize("hasRole('CUSTOMER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Remove the caller's like. Customer only")
    public void unlike(@PathVariable UUID id) {
        productReviewService.unlike(id);
    }

    @DeleteMapping("/api/v1/product-reviews/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Delete a review. Admin only")
    public ResponseEntity<Void> delete(@PathVariable UUID id) {
        productReviewService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
