package com.cartgenie.service;

import com.cartgenie.dto.AuditLogResponse;
import com.cartgenie.entity.AuditLog;
import com.cartgenie.entity.Role;
import com.cartgenie.entity.User;
import com.cartgenie.exception.ForbiddenException;
import com.cartgenie.repository.AuditLogRepository;
import com.cartgenie.security.CurrentUser;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Writes and lists the audit trail. Rows can be added but never changed or deleted. */
@Service
public class AuditService {

    /**
     * Action names stored in the audit log. Existing rows keep these values, so do not rename them.
     */
    public static final String REGISTER = "REGISTER";
    public static final String ORDER_PLACED = "ORDER_PLACED";
    public static final String PAYMENT = "PAYMENT";
    public static final String CANCEL = "CANCEL";
    public static final String REFUND_APPROVED = "REFUND_APPROVED";
    public static final String REFUND_REJECTED = "REFUND_REJECTED";
    public static final String REFUND_AUTO_APPROVED = "REFUND_AUTO_APPROVED";
    public static final String REFUND_REQUESTED = "REFUND_REQUESTED";
    public static final String INVENTORY_CREATED = "INVENTORY_CREATED";
    public static final String INVENTORY_UPDATED = "INVENTORY_UPDATED";
    public static final String REVIEW_CREATED = "REVIEW_CREATED";
    public static final String REVIEW_DELETED = "REVIEW_DELETED";
    public static final String ROLE_CHANGED = "ROLE_CHANGED";
    public static final String FUNDS_ADDED = "FUNDS_ADDED";
    public static final String AGENT_REFUNDS_SWITCHED = "AGENT_REFUNDS_SWITCHED";
    public static final String REFUND_POLICY_CHANGED = "REFUND_POLICY_CHANGED";

    private final AuditLogRepository auditLogRepository;
    private final CurrentUser currentUser;

    public AuditService(AuditLogRepository auditLogRepository, CurrentUser currentUser) {
        this.auditLogRepository = auditLogRepository;
        this.currentUser = currentUser;
    }

    /**
     * Adds an audit row. It joins the caller's transaction, so no row is kept if the action rolls
     * back.
     *
     * @param actor user who did the action
     * @param actorRole role the actor used, kept as it was at the time
     * @param action one of the action names in this class
     * @param entityType kind of record affected, such as {@code ORDER}
     * @param entityId id of the affected record
     * @param detail short free text. The column holds 2000 characters
     */
    @Transactional
    public void record(User actor, Role actorRole, String action, String entityType, UUID entityId, String detail) {
        AuditLog log = new AuditLog();
        log.setActor(actor);
        log.setActorRole(actorRole);
        log.setAction(action);
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setDetail(detail);
        auditLogRepository.save(log);
    }

    /**
     * Returns the whole audit log, newest first.
     *
     * @return all audit rows
     * @throws ForbiddenException if the caller is not an admin
     */
    @Transactional(readOnly = true)
    public List<AuditLogResponse> listForAdmin() {
        if (currentUser.requireDetails().getRole() != Role.ADMIN) {
            throw new ForbiddenException("Admin role required");
        }
        return auditLogRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(AuditLogResponse::from)
                .toList();
    }
}
