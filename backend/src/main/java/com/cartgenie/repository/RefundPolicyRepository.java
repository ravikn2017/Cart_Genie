package com.cartgenie.repository;

import com.cartgenie.entity.RefundPolicy;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Reads and saves the refund policy. It has one row, with id {@link RefundPolicy#SINGLETON_ID}.
 */
public interface RefundPolicyRepository extends JpaRepository<RefundPolicy, Short> {
}
