package com.cartgenie.controller;

import com.cartgenie.dto.PublicRefundPolicyResponse;
import com.cartgenie.service.RefundPolicyService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public endpoint for the refund terms shown to customers. */
@RestController
@RequestMapping("/api/v1/refund-terms")
@Tag(name = "Refund terms")
public class RefundTermsController {

    private final RefundPolicyService refundPolicyService;

    public RefundTermsController(RefundPolicyService refundPolicyService) {
        this.refundPolicyService = refundPolicyService;
    }

    /**
     * Returns the public refund terms.
     *
     * @return the terms, without the auto-refund limit
     */
    @GetMapping
    @SecurityRequirements
    @Operation(summary = "Read the customer refund and return terms. Public")
    public PublicRefundPolicyResponse get() {
        return refundPolicyService.getPublicTerms();
    }
}
