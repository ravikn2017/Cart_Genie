package com.cartgenie.repository;

import com.cartgenie.entity.AuditLog;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Reads and inserts audit rows. The database rejects updates and deletes. */
public interface AuditLogRepository extends JpaRepository<AuditLog, UUID> {

    /**
     * Lists the actions of one user.
     *
     * @param actorId user id
     * @return the user's audit rows, in no fixed order
     */
    List<AuditLog> findByActorId(UUID actorId);

    /**
     * Lists every audit row, newest first.
     *
     * @return all audit rows
     */
    List<AuditLog> findAllByOrderByCreatedAtDesc();
}
