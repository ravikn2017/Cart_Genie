package com.cartgenie.repository;

import com.cartgenie.entity.Order;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Reads and saves orders. */
public interface OrderRepository extends JpaRepository<Order, UUID> {

    /**
     * Lists a user's orders.
     *
     * @param userId customer id
     * @return the orders, in no fixed order
     */
    List<Order> findByUserId(UUID userId);

    /**
     * Lists a user's orders, newest first.
     *
     * @param userId customer id
     * @return the orders
     */
    List<Order> findByUserIdOrderByCreatedAtDesc(UUID userId);

    /**
     * Lists every order, newest first.
     *
     * @return all orders
     */
    List<Order> findAllByOrderByCreatedAtDesc();

    /**
     * Loads an order and locks its row until the transaction ends, so two requests cannot change
     * its status at the same time.
     *
     * @param id order id
     * @return the locked order, or empty
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from Order o where o.id = :id")
    Optional<Order> findByIdForUpdate(@Param("id") UUID id);
}
