package com.cartgenie.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * Request to change a product. Null fields stay as they are. A blank optional text field clears the
 * stored value.
 *
 * @param name new name, which cannot be blank
 * @param description new description
 * @param brand new brand
 * @param category new category
 * @param imageUrl new image address, starting with http:// or https://
 * @param priceCents new price in cents
 * @param stockQuantity new stock level, replacing the old one
 */
public record UpdateInventoryRequest(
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
        @Min(value = 0, message = "Price cannot be negative")
        Long priceCents,
        @Min(value = 0, message = "Stock quantity cannot be negative")
        Integer stockQuantity
) {
}
