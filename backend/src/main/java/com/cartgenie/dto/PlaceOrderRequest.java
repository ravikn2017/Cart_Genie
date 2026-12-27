package com.cartgenie.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record PlaceOrderRequest(
        @NotEmpty(message = "Order must include at least one item")
        List<@Valid OrderLineRequest> items
) {
}
