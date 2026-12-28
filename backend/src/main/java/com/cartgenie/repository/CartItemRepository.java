package com.cartgenie.repository;

import com.cartgenie.entity.CartItem;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Reads and saves cart lines. */
public interface CartItemRepository extends JpaRepository<CartItem, UUID> {

    /**
     * Lists the lines of a cart and loads their products in the same query, which avoids one extra
     * query per line.
     *
     * @param cartId cart id
     * @return the lines with their products
     */
    @Query("select item from CartItem item join fetch item.inventoryItem where item.cart.id = :cartId")
    List<CartItem> findByCartId(@Param("cartId") UUID cartId);

    /**
     * Finds the line for a product in a cart.
     *
     * @param cartId cart id
     * @param inventoryId product id
     * @return the line, or empty when the product is not in the cart
     */
    Optional<CartItem> findByCartIdAndInventoryItemId(UUID cartId, UUID inventoryId);

    /**
     * Removes every line of a cart. The cart itself stays.
     *
     * @param cartId cart id
     */
    void deleteByCartId(UUID cartId);
}
