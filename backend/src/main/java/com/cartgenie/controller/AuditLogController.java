package com.cartgenie.controller;

import com.cartgenie.dto.AuditLogResponse;
import com.cartgenie.service.AuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Read-only endpoint for the audit log. */
@RestController
@RequestMapping("/api/v1/audit-logs")
@Tag(name = "Audit logs")
public class AuditLogController {

    private final AuditService auditService;

    public AuditLogController(AuditService auditService) {
        this.auditService = auditService;
    }

    /**
     * Returns the whole audit log. Admin only.
     *
     * @return all audit rows, newest first
     */
    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Read the audit log. Admin only. Insert only")
    public List<AuditLogResponse> list() {
        return auditService.listForAdmin();
    }
}
