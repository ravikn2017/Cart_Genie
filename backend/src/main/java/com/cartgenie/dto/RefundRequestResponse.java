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

/**
 * A refund request with the product, the people involved and the current order state.
 *
 * @param id refund request id
 * @param orderId order id
 * @param orderItemId refunded line, or null for a full refund
 * @param productSku SKU of the line, or every SKU in the order for a full refund
 * @param productName name of the line, or every product name in the order for a full refund
 * @param amountCents refund amount in cents
 * @param reason reason given
 * @param status current status of the request
 * @param requestedByUserId user who filed it
 * @param requestedByName name of that user
 * @param requestedByRole role that user acted in
 * @param onBehalfOfUserId customer the assistant filed for, or null
 * @param decidedByUserId staff member who decided, or null
 * @param decidedByName name of that staff member, or null
 * @param createdAt when it was filed
 * @param decidedAt when it was decided, or null while waiting
 * @param orderStatus current status of the order
 * @param refundedCents amount returned on the order in cents
 * @param customerUserId customer who owns the order
 * @param customerName name of that customer
 * @param customerEmail email of that customer
 */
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
        long refundedCents,
        UUID customerUserId,
        String customerName,
        String customerEmail
) {

    /**
     * Builds the response from a request.
     *
     * @param row refund request to convert
     * @param items every line of the order, used to name the products of a full refund
     * @return the response
     */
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
        User customer = order.getUser();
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
                order.getRefundedCents(),
                customer.getId(),
                customer.getName(),
                customer.getEmail()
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
