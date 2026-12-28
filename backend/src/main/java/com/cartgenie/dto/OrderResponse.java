package com.cartgenie.dto;

import com.cartgenie.entity.Order;
import com.cartgenie.entity.OrderItem;
import com.cartgenie.entity.OrderStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * An order with its lines.
 *
 * @param id order id
 * @param userId customer who placed it
 * @param status current status
 * @param totalCents order total in cents
 * @param refundedCents amount returned so far in cents
 * @param createdAt when it was placed
 * @param items order lines
 */
public record OrderResponse(
        UUID id,
        UUID userId,
        OrderStatus status,
        long totalCents,
        long refundedCents,
        Instant createdAt,
        List<OrderItemResponse> items
) {

    /**
     * Builds the response from an order and its lines.
     *
     * @param order order to convert
     * @param items lines of that order
     * @return the response
     */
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
