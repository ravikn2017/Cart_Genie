package com.cartgenie.repository;

import com.cartgenie.entity.AgentTurn;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AgentTurnRepository extends JpaRepository<AgentTurn, UUID> {

    boolean existsByTurnId(UUID turnId);

    Optional<AgentTurn> findByTurnId(UUID turnId);

    List<AgentTurn> findAllByOrderByCreatedAtDesc();
}
