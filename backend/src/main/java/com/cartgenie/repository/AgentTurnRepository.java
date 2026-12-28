package com.cartgenie.repository;

import com.cartgenie.entity.AgentTurn;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Reads and saves assistant flight records. */
public interface AgentTurnRepository extends JpaRepository<AgentTurn, UUID> {

    /**
     * Checks whether a turn is already saved.
     *
     * @param turnId id created by the agent
     * @return true when the turn exists
     */
    boolean existsByTurnId(UUID turnId);

    /**
     * Finds a turn by the agent's id, not by the row id.
     *
     * @param turnId id created by the agent
     * @return the turn, or empty
     */
    Optional<AgentTurn> findByTurnId(UUID turnId);

    /**
     * Lists every turn, newest first.
     *
     * @return all turns, including their full records
     */
    List<AgentTurn> findAllByOrderByCreatedAtDesc();
}
