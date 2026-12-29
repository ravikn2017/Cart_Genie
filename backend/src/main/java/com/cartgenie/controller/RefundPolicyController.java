package com.cartgenie.controller;

import com.cartgenie.dto.AgentRefundsSwitchRequest;
import com.cartgenie.dto.RefundPolicyResponse;
import com.cartgenie.dto.UpdateRefundPolicyRequest;
import com.cartgenie.service.RefundPolicyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints where staff read the refund policy and admins change it. */
@RestController
@RequestMapping("/api/v1/refund-policy")
@Tag(name = "Refund policy")
public class RefundPolicyController {

    private final RefundPolicyService refundPolicyService;

    public RefundPolicyController(RefundPolicyService refundPolicyService) {
        this.refundPolicyService = refundPolicyService;
    }

    /**
     * Returns the full policy. Store manager or admin.
     *
     * @return the policy
     */
    @GetMapping
    @PreAuthorize("hasAnyRole('STORE_MANAGER', 'ADMIN')")
    @Operation(summary = "Read the refund rules. Store manager or admin. Staff refunds do not use these rules")
    public RefundPolicyResponse get() {
        return refundPolicyService.getForStaff();
    }

    /**
     * Changes the given policy fields. Admin only.
     *
     * @param request fields to change
     * @return the updated policy
     * @throws com.cartgenie.exception.BadRequestException if no field is given or a value is out of
     *     range
     */
    @PatchMapping
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Change the refund rules. Admin only. Omitted fields stay as they are")
    public RefundPolicyResponse update(@Valid @RequestBody UpdateRefundPolicyRequest request) {
        return refundPolicyService.update(request);
    }

    /**
     * Turns assistant refunds on or off. Admin only. Save rules does not change this switch.
     *
     * @param request enabled flag and a required reason
     * @return the updated policy
     * @throws com.cartgenie.exception.BadRequestException if the reason is missing
     */
    @PutMapping("/agent-refunds")
    @PreAuthorize("hasRole('ADMIN')")
    @Operation(summary = "Turn assistant refunds on or off. Admin only. A reason is required")
    public RefundPolicyResponse setAgentRefunds(@Valid @RequestBody AgentRefundsSwitchRequest request) {
        return refundPolicyService.setAgentRefundsEnabled(request.enabled(), request.reason());
    }
}
