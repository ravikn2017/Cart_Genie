package com.cartgenie.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateInventoryRequest(
        @NotBlank(message = "SKU is required")
        @Size(max = 64, message = "SKU is too long")
        String sku,
        @NotBlank(message = "Name is required")
        @Size(max = 255, message = "Name is too long")
        String name,
        @Size(max = 2000, message = "Description is too long")
        String description,
        @Size(max = 255, message = "Brand is too long")
        String brand,
        @Size(max = 64, message = "Category is too long")
        String category,
        @Size(max = 2000, message = "Image URL is too long")
        String imageUrl,
        @NotNull(message = "Price is required")
        @Min(value = 0, message = "Price cannot be negative")
        Long priceCents,
        @NotNull(message = "Stock quantity is required")
        @Min(value = 0, message = "Stock quantity cannot be negative")
        Integer stockQuantity
) {
}
