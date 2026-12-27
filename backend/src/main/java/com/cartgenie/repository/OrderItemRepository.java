package com.cartgenie.repository;

import com.cartgenie.entity.OrderItem;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderItemRepository extends JpaRepository<OrderItem, UUID> {

    List<OrderItem> findByOrderId(UUID orderId);

    Optional<OrderItem> findByIdAndOrderId(UUID id, UUID orderId);
}
