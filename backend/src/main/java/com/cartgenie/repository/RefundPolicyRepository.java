package com.cartgenie.repository;

import com.cartgenie.entity.RefundPolicy;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RefundPolicyRepository extends JpaRepository<RefundPolicy, Short> {
}
