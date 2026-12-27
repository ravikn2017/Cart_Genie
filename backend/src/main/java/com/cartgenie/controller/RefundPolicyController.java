package com.cartgenie.controller;

import com.cartgenie.dto.RefundPolicyResponse;
import com.cartgenie.dto.UpdateRefundPolicyRequest;
import com.cartgenie.service.RefundPolicyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/refund-policy")
@Tag(name = "Refund policy")
public class RefundPolicyController {

    private final RefundPolicyService refundPolicyService;

    public RefundPolicyController(RefundPolicyService refundPolicyService) {
        this.refundPolicyService = refundPolicyService;
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('STORE_MANAGER', 'ADMIN')")
    @Operation(summary = "Read the refund rules. Store manager or admin. Staff refunds do not use these rules")
    public RefundPolicyResponse get() {
        return refundPolicyService.getForStaff();
    }

    @PatchMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Change the refund rules. Admin only. Omitted fields stay as they are")
    public RefundPolicyResponse update(@Valid @RequestBody UpdateRefundPolicyRequest request) {
        return refundPolicyService.update(request);
    }
}
