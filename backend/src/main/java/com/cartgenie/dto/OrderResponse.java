package com.cartgenie.dto;

import com.cartgenie.entity.Order;
import com.cartgenie.entity.OrderItem;
import com.cartgenie.entity.OrderStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderResponse(
        UUID id,
        UUID userId,
        OrderStatus status,
        long totalCents,
        long refundedCents,
        Instant createdAt,
        List<OrderItemResponse> items
) {

    public static OrderResponse from(Order order, List<OrderItem> items) {
        List<OrderItemResponse> lines = items.stream()
                .map(item -> new OrderItemResponse(
                        item.getId(),
                        item.getInventoryItem().getId(),
                        item.getInventoryItem().getSku(),
                        item.getInventoryItem().getName(),
                        item.getQuantity(),
                        item.getUnitPriceCents()
                ))
                .toList();
        return new OrderResponse(
                order.getId(),
                order.getUser().getId(),
                order.getStatus(),
                order.getTotalCents(),
                order.getRefundedCents(),
                order.getCreatedAt(),
                lines
        );
    }
}
