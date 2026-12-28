package com.cartgenie.dto;

import java.util.List;
import java.util.UUID;

/**
 * The caller's cart.
 *
 * @param id cart id, or null when the user has no cart yet
 * @param items cart lines
 */
public record CartResponse(
        UUID id,
        List<CartItemResponse> items
) {
}
