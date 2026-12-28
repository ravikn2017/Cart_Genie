package com.cartgenie.repository;

import com.cartgenie.entity.OrderItem;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Reads and saves order lines. */
public interface OrderItemRepository extends JpaRepository<OrderItem, UUID> {

    /**
     * Lists the lines of an order.
     *
     * @param orderId order id
     * @return the order's lines
     */
    List<OrderItem> findByOrderId(UUID orderId);

    /**
     * Finds a line only if it belongs to the given order.
     *
     * @param id line id
     * @param orderId order the line must belong to
     * @return the line, or empty
     */
    Optional<OrderItem> findByIdAndOrderId(UUID id, UUID orderId);
}
