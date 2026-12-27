package com.cartgenie.dto;

import com.cartgenie.entity.AuditLog;
import com.cartgenie.entity.Role;
import java.time.Instant;
import java.util.UUID;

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
