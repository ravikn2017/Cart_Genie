package com.cartgenie.controller;

import com.cartgenie.dto.RefundPolicyResponse;
import com.cartgenie.service.RefundPolicyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Lets the shopping assistant read the full refund policy with an AGENT token. */
@RestController
@RequestMapping("/api/v1/agent/refund-policy")
@Tag(name = "Agent refund policy")
public class AgentRefundPolicyController {

    private final RefundPolicyService refundPolicyService;

    public AgentRefundPolicyController(RefundPolicyService refundPolicyService) {
        this.refundPolicyService = refundPolicyService;
    }

    /**
     * Returns the refund policy.
     *
     * @return the policy, including the auto-refund limit
     */
    @GetMapping
    @PreAuthorize("hasRole('AGENT')")
    @Operation(summary = "Read the refund rules with an AGENT token. Customer, manager, and admin tokens are refused")
    public RefundPolicyResponse get() {
        return refundPolicyService.getForAgent();
    }
}
