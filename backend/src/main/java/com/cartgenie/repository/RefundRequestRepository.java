package com.cartgenie.repository;

import com.cartgenie.entity.RefundRequest;
import com.cartgenie.entity.RefundRequestStatus;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** Reads and saves refund requests. */
public interface RefundRequestRepository extends JpaRepository<RefundRequest, UUID> {

    /**
     * Lists every refund request, newest first.
     *
     * @return all refund requests
     */
    List<RefundRequest> findAllByOrderByCreatedAtDesc();

    /**
     * Checks whether an order has a request in the given status.
     *
     * @param orderId order id
     * @param status status to look for
     * @return true when at least one exists
     */
    boolean existsByOrder_IdAndStatus(UUID orderId, RefundRequestStatus status);

    /**
     * Loads a request and locks its row, so two staff members cannot decide it at the same time.
     *
     * @param id refund request id
     * @return the locked request, or empty
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RefundRequest r where r.id = :id")
    Optional<RefundRequest> findByIdForUpdate(@Param("id") UUID id);
}
