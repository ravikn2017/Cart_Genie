package com.cartgenie.repository;

import com.cartgenie.entity.Cart;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Reads and saves carts. */
public interface CartRepository extends JpaRepository<Cart, UUID> {

    /**
     * Finds a user's cart.
     *
     * @param userId owner id
     * @return the cart, or empty when the user has not added anything yet
     */
    Optional<Cart> findByUserId(UUID userId);
}
