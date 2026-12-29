package com.cartgenie.dto;

import com.cartgenie.entity.RefundPolicy;

/**
 * Refund terms that anyone can read. The auto-refund limit is left out, so customers cannot see how
 * much is approved without staff.
 *
 * @param refundWindowDays days after the order in which a refund can be requested
 * @param allowPartialRefund whether partial refunds are offered
 * @param maxPartialPercent largest partial refund, as a percent of the line total
 * @param customerTerms terms text
 * @param refundFollowUpLimit follow-up limit for refund chats, applied by the Python agent
 * @param orderFollowUpLimit follow-up limit for order chats, applied by the Python agent
 * @param unresolvedHandoffTurns unanswered chat turns before a handoff, applied by the Python agent
 */
public record PublicRefundPolicyResponse(
        int refundWindowDays,
        boolean allowPartialRefund,
        int maxPartialPercent,
        String customerTerms,
        int refundFollowUpLimit,
        int orderFollowUpLimit,
        int unresolvedHandoffTurns
) {

    /**
     * Builds the public view of the policy.
     *
     * @param policy stored policy
     * @return the response
     */
    public static PublicRefundPolicyResponse from(RefundPolicy policy) {
        return new PublicRefundPolicyResponse(
                policy.getRefundWindowDays(),
                policy.isAllowPartialRefund(),
                policy.getMaxPartialPercent(),
                policy.getCustomerTerms(),
                policy.getRefundFollowUpLimit(),
                policy.getOrderFollowUpLimit(),
                policy.getUnresolvedHandoffTurns()
        );
    }
}
