package com.cartgenie.dto;

import com.cartgenie.entity.AuditLog;
import com.cartgenie.entity.Role;
import java.time.Instant;
import java.util.UUID;

/**
 * One audit row.
 *
 * @param id audit row id
 * @param actorId user who did the action, or null when none was stored
 * @param actorRole role the actor had at the time
 * @param action action name, such as {@code PAYMENT}
 * @param entityType kind of record affected, such as {@code ORDER}
 * @param entityId id of the affected record
 * @param detail short free-text detail
 * @param createdAt when it happened
 */
public record AuditLogResponse(
        UUID id,
        UUID actorId,
        Role actorRole,
        String action,
        String entityType,
        UUID entityId,
        String detail,
        Instant createdAt
) {

    /**
     * Builds the response from an audit row.
     *
     * @param log row to convert
     * @return the response
     */
    public static AuditLogResponse from(AuditLog log) {
        UUID actorId = log.getActor() == null ? null : log.getActor().getId();
        return new AuditLogResponse(
                log.getId(),
                actorId,
                log.getActorRole(),
                log.getAction(),
                log.getEntityType(),
                log.getEntityId(),
                log.getDetail(),
                log.getCreatedAt()
        );
    }
}
