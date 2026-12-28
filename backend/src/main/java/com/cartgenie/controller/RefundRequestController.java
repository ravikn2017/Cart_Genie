package com.cartgenie.controller;

import com.cartgenie.dto.CreateRefundRequest;
import com.cartgenie.dto.RefundRequestResponse;
import com.cartgenie.service.RefundRequestService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints for filing, listing and deciding refunds. */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "Refund requests")
public class RefundRequestController {

    private final RefundRequestService refundRequestService;

    public RefundRequestController(RefundRequestService refundRequestService) {
        this.refundRequestService = refundRequestService;
    }

    /**
     * Files a refund for an order. Staff refunds pay out at once. Agent refunds follow the policy.
     *
     * @param id order id
     * @param request reason, plus a line and amount for a partial refund
     * @return the saved request, with status 201
     * @throws com.cartgenie.exception.BadRequestException if the reason, line or amount is invalid,
     *     or the policy refuses it
     * @throws com.cartgenie.exception.NotFoundException if the order or line does not exist, or an
     *     agent asks for another customer's order
     * @throws com.cartgenie.exception.InvalidOrderStateException if the order cannot be refunded
     */
    @PostMapping("/orders/{id}/refund-requests")
    @PreAuthorize("hasAnyRole('STORE_MANAGER', 'ADMIN', 'AGENT')")
    @Operation(summary = "File a refund. Staff requests are approved and the money moves in this call. Agent requests follow the auto-refund limit. A reason of at least 20 characters is required")
    public ResponseEntity<RefundRequestResponse> file(
            @PathVariable UUID id,
            @Valid @RequestBody CreateRefundRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(refundRequestService.file(id, request));
    }

    /**
     * Returns every refund request. Store manager or admin.
     *
     * @return the refund requests, newest first
     */
    @GetMapping("/refund-requests")
    @PreAuthorize("hasAnyRole('STORE_MANAGER', 'ADMIN')")
    @Operation(summary = "List refund requests with the reason, amount, product, and who asked and decided")
    public List<RefundRequestResponse> list() {
        return refundRequestService.list();
    }

    /**
     * Approves a waiting request and returns the money. Store manager or admin.
     *
     * @param id refund request id
     * @return the approved request
     * @throws com.cartgenie.exception.NotFoundException if the request does not exist
     * @throws com.cartgenie.exception.InvalidOrderStateException if the request is not waiting or
     *     the order is no longer paid
     */
    @PostMapping("/refund-requests/{id}/approve")
    @PreAuthorize("hasAnyRole('STORE_MANAGER', 'ADMIN')")
    @Operation(summary = "Approve a refund request that is waiting. Money moves and the case closes")
    public RefundRequestResponse approve(@PathVariable UUID id) {
        return refundRequestService.approve(id);
    }

    /**
     * Rejects a waiting request. Store manager or admin.
     *
     * @param id refund request id
     * @return the rejected request
     * @throws com.cartgenie.exception.NotFoundException if the request does not exist
     * @throws com.cartgenie.exception.InvalidOrderStateException if the request is not waiting
     */
    @PostMapping("/refund-requests/{id}/reject")
    @PreAuthorize("hasAnyRole('STORE_MANAGER', 'ADMIN')")
    @Operation(summary = "Reject a refund request that is waiting. No money moves")
    public RefundRequestResponse reject(@PathVariable UUID id) {
        return refundRequestService.reject(id);
    }
}
