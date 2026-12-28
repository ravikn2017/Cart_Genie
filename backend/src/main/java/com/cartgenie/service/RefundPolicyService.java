package com.cartgenie.service;

import com.cartgenie.dto.PublicRefundPolicyResponse;
import com.cartgenie.dto.RefundPolicyResponse;
import com.cartgenie.dto.UpdateRefundPolicyRequest;
import com.cartgenie.entity.RefundPolicy;
import com.cartgenie.entity.Role;
import com.cartgenie.exception.BadRequestException;
import com.cartgenie.exception.ForbiddenException;
import com.cartgenie.repository.RefundPolicyRepository;
import com.cartgenie.security.CurrentUser;
import com.cartgenie.security.Roles;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reads and changes the refund policy, and applies it to refunds filed by the shopping assistant.
 * Staff refunds do not use these rules.
 */
@Service
public class RefundPolicyService {

    private static final Short POLICY_ID = RefundPolicy.SINGLETON_ID;

    private final RefundPolicyRepository refundPolicyRepository;
    private final CurrentUser currentUser;

    public RefundPolicyService(RefundPolicyRepository refundPolicyRepository, CurrentUser currentUser) {
        this.refundPolicyRepository = refundPolicyRepository;
        this.currentUser = currentUser;
    }

    /**
     * Returns the terms anyone can read, without the auto-refund limit.
     *
     * @return the public terms
     * @throws IllegalStateException if the policy row was not seeded
     */
    @Transactional(readOnly = true)
    public PublicRefundPolicyResponse getPublicTerms() {
        return PublicRefundPolicyResponse.from(load());
    }

    /**
     * Returns the full policy to staff.
     *
     * @return the policy
     * @throws ForbiddenException if the caller is not staff
     * @throws IllegalStateException if the policy row was not seeded
     */
    @Transactional(readOnly = true)
    public RefundPolicyResponse getForStaff() {
        Role role = currentUser.requireDetails().getRole();
        if (!Roles.isStaff(role)) {
            throw new ForbiddenException("Store manager role required");
        }
        return RefundPolicyResponse.from(load());
    }

    /**
     * Returns the full policy to the assistant.
     *
     * @return the policy
     * @throws ForbiddenException if the caller does not hold an AGENT token
     * @throws IllegalStateException if the policy row was not seeded
     */
    @Transactional(readOnly = true)
    public RefundPolicyResponse getForAgent() {
        if (currentUser.requireDetails().getRole() != Role.AGENT) {
            throw new ForbiddenException("Agent role required");
        }
        return RefundPolicyResponse.from(load());
    }

    /**
     * Changes the fields that are present in the request and keeps the rest. The ranges are checked
     * here as well as on the request, so direct service calls are covered too.
     *
     * @param request fields to change
     * @return the updated policy
     * @throws ForbiddenException if the caller is not an admin
     * @throws BadRequestException if no field is given or a value is out of range
     * @throws IllegalStateException if the policy row was not seeded
     */
    @Transactional
    public RefundPolicyResponse update(UpdateRefundPolicyRequest request) {
        requireAdmin();
        if (request == null || allFieldsMissing(request)) {
            throw new BadRequestException("At least one refund policy field is required");
        }
        RefundPolicy policy = load();
        if (request.autoRefundLimitPercent() != null) {
            if (request.autoRefundLimitPercent() < 0 || request.autoRefundLimitPercent() > 100) {
                throw new BadRequestException("Auto refund limit percent must be between 0 and 100");
            }
            policy.setAutoRefundLimitPercent(request.autoRefundLimitPercent());
        }
        if (request.refundWindowDays() != null) {
            if (request.refundWindowDays() < 1) {
                throw new BadRequestException("Refund window must be at least 1 day");
            }
            policy.setRefundWindowDays(request.refundWindowDays());
        }
        if (request.allowPartialRefund() != null) {
            policy.setAllowPartialRefund(request.allowPartialRefund());
        }
        if (request.maxPartialPercent() != null) {
            if (request.maxPartialPercent() < 1 || request.maxPartialPercent() > 100) {
                throw new BadRequestException("Max partial percent must be between 1 and 100");
            }
            policy.setMaxPartialPercent(request.maxPartialPercent());
        }
        if (request.customerTerms() != null) {
            String terms = request.customerTerms().trim();
            if (terms.length() < 20 || terms.length() > 4000) {
                throw new BadRequestException("Customer terms must be 20 to 4000 characters");
            }
            policy.setCustomerTerms(terms);
        }
        if (request.refundFollowUpLimit() != null) {
            if (request.refundFollowUpLimit() < 1 || request.refundFollowUpLimit() > 20) {
                throw new BadRequestException("Refund follow-up limit must be between 1 and 20");
            }
            policy.setRefundFollowUpLimit(request.refundFollowUpLimit());
        }
        if (request.orderFollowUpLimit() != null) {
            if (request.orderFollowUpLimit() < 1 || request.orderFollowUpLimit() > 20) {
                throw new BadRequestException("Order follow-up limit must be between 1 and 20");
            }
            policy.setOrderFollowUpLimit(request.orderFollowUpLimit());
        }
        return RefundPolicyResponse.from(refundPolicyRepository.save(policy));
    }

    /**
     * Checks an agent refund against the refund window. A partial refund must also be allowed by
     * the policy and stay within its percent cap.
     *
     * @param orderCreatedAt when the order was placed
     * @param partial true for a partial refund of one line
     * @param lineTotalCents value of the line in cents. Not used for a full refund
     * @param amountCents amount to refund in cents
     * @throws BadRequestException if the policy does not allow the refund
     * @throws IllegalStateException if the policy row was not seeded
     */
    @Transactional(readOnly = true)
    public void assertAgentRefundAllowed(
            Instant orderCreatedAt,
            boolean partial,
            long lineTotalCents,
            long amountCents
    ) {
        RefundPolicy policy = load();
        if (orderCreatedAt == null) {
            throw new BadRequestException("Order date is missing");
        }
        Instant windowEnds = orderCreatedAt.plus(policy.getRefundWindowDays(), ChronoUnit.DAYS);
        if (Instant.now().isAfter(windowEnds)) {
            throw new BadRequestException("Order is outside the refund window");
        }
        // A full refund only has to be inside the window.
        if (!partial) {
            return;
        }
        if (!policy.isAllowPartialRefund()) {
            throw new BadRequestException("Partial refunds are not allowed");
        }
        long maxPartialCents;
        try {
            // Integer division rounds the cap down to a whole cent.
            maxPartialCents = Math.multiplyExact(lineTotalCents, policy.getMaxPartialPercent()) / 100;
        } catch (ArithmeticException ex) {
            throw new BadRequestException("Line total is too large");
        }
        if (amountCents > maxPartialCents) {
            throw new BadRequestException("Partial amount exceeds the policy percent");
        }
    }

    /**
     * Returns the current auto-refund limit, so it can be noted in the audit log.
     *
     * @return the limit as a percent of the item value
     * @throws IllegalStateException if the policy row was not seeded
     */
    @Transactional(readOnly = true)
    public int currentAutoRefundLimitPercent() {
        return load().getAutoRefundLimitPercent();
    }

    /**
     * Tells whether a refund is small enough to approve without staff. It must be at or under the
     * policy's percent of the item value. A zero percent never approves automatically.
     *
     * @param itemValueCents line total, or the order total for a full refund, in cents
     * @param amountCents amount to refund in cents
     * @return true when the refund can be approved automatically
     * @throws BadRequestException if the amounts are too large to compare
     * @throws IllegalStateException if the policy row was not seeded
     */
    @Transactional(readOnly = true)
    public boolean withinAutoRefundLimit(long itemValueCents, long amountCents) {
        if (itemValueCents <= 0 || amountCents <= 0) {
            return false;
        }
        int percent = load().getAutoRefundLimitPercent();
        if (percent <= 0) {
            return false;
        }
        try {
            // Multiply both sides instead of dividing, so rounding cannot affect the result.
            long amountScaled = Math.multiplyExact(amountCents, 100L);
            long limitScaled = Math.multiplyExact(itemValueCents, percent);
            return amountScaled <= limitScaled;
        } catch (ArithmeticException ex) {
            throw new BadRequestException("Refund amount is too large");
        }
    }

    private boolean allFieldsMissing(UpdateRefundPolicyRequest request) {
        return request.autoRefundLimitPercent() == null
                && request.refundWindowDays() == null
                && request.allowPartialRefund() == null
                && request.maxPartialPercent() == null
                && request.customerTerms() == null
                && request.refundFollowUpLimit() == null
                && request.orderFollowUpLimit() == null;
    }

    private void requireAdmin() {
        if (currentUser.requireDetails().getRole() != Role.ADMIN) {
            throw new ForbiddenException("Admin role required");
        }
    }

    private RefundPolicy load() {
        return refundPolicyRepository.findById(POLICY_ID)
                .orElseThrow(() -> new IllegalStateException("Refund policy is not seeded"));
    }
}
