package com.cartgenie.dto;

import com.cartgenie.entity.Order;
import com.cartgenie.entity.OrderItem;
import com.cartgenie.entity.OrderStatus;
import com.cartgenie.entity.RefundRequest;
import com.cartgenie.entity.RefundRequestStatus;
import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

public record RefundRequestResponse(
        UUID id,
        UUID orderId,
        UUID orderItemId,
        String productSku,
        String productName,
        long amountCents,
        String reason,
        RefundRequestStatus status,
        UUID requestedByUserId,
        String requestedByName,
        Role requestedByRole,
        UUID onBehalfOfUserId,
        UUID decidedByUserId,
        String decidedByName,
        Instant createdAt,
        Instant decidedAt,
        OrderStatus orderStatus,
        long refundedCents
) {

    public static RefundRequestResponse from(RefundRequest row, List<OrderItem> items) {
        Order order = row.getOrder();
        OrderItem line = row.getOrderItem();
        String productSku;
        String productName;
        if (line != null) {
            productSku = line.getInventoryItem().getSku();
            productName = line.getInventoryItem().getName();
        } else {
            productSku = join(items, true);
            productName = join(items, false);
        }
        User requestedBy = row.getRequestedBy();
        User decidedBy = row.getDecidedBy();
        User onBehalfOf = row.getOnBehalfOf();
        return new RefundRequestResponse(
                row.getId(),
                order.getId(),
                line == null ? null : line.getId(),
                productSku,
                productName,
                row.getAmountCents(),
                row.getReason(),
                row.getStatus(),
                requestedBy.getId(),
                requestedBy.getName(),
                row.getRequestedByRole(),
                onBehalfOf == null ? null : onBehalfOf.getId(),
                decidedBy == null ? null : decidedBy.getId(),
                decidedBy == null ? null : decidedBy.getName(),
                row.getCreatedAt(),
                row.getDecidedAt(),
                order.getStatus(),
                order.getRefundedCents()
        );
    }

    private static String join(List<OrderItem> items, boolean sku) {
        if (items.isEmpty()) {
            return null;
        }
        return items.stream()
                .map(item -> sku ? item.getInventoryItem().getSku() : item.getInventoryItem().getName())
                .distinct()
                .collect(Collectors.joining(", "));
    }
}
