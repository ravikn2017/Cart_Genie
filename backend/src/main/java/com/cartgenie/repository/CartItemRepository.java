package com.cartgenie.repository;

import com.cartgenie.entity.CartItem;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CartItemRepository extends JpaRepository<CartItem, UUID> {

    @Query("select item from CartItem item join fetch item.inventoryItem where item.cart.id = :cartId")
    List<CartItem> findByCartId(@Param("cartId") UUID cartId);

    Optional<CartItem> findByCartIdAndInventoryItemId(UUID cartId, UUID inventoryId);

    void deleteByCartId(UUID cartId);
}
