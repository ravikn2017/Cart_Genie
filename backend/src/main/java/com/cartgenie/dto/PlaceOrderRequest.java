package com.cartgenie.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

/**
 * Request to place an order without using the cart.
 *
 * @param items lines to order. Each product may appear once
 */
public record PlaceOrderRequest(
        @NotEmpty(message = "Order must include at least one item")
        List<@Valid OrderLineRequest> items
) {
}
