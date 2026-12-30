package com.cartgenie.dto;

import com.cartgenie.entity.RefundPolicy;

/**
 * Every refund rule, for staff and the agent. {@link PublicRefundPolicyResponse} is the public
 * version.
 *
 * @param autoRefundLimitPercent largest refund approved without staff, as a percent of the item
 *     value
 * @param refundWindowDays days after the order in which an agent refund is accepted
 * @param allowPartialRefund whether partial refunds are offered
 * @param maxPartialPercent largest partial refund, as a percent of the line total
 * @param customerTerms terms text shown to customers
 * @param refundFollowUpLimit follow-up limit for refund chats, applied by the Python agent
 * @param orderFollowUpLimit follow-up limit for order chats, applied by the Python agent
 * @param unresolvedHandoffTurns unanswered chat turns before a handoff, applied by the Python agent
 * @param cleanRecordMinReviews reviews a product needs for a clean record. Zero switches it off
 * @param cleanRecordMinRating lowest rating a product with a clean record may have
 * @param agentRefundsEnabled whether the assistant may file new refunds
 */
public record RefundPolicyResponse(
        int autoRefundLimitPercent,
        int refundWindowDays,
        boolean allowPartialRefund,
        int maxPartialPercent,
        String customerTerms,
        int refundFollowUpLimit,
        int orderFollowUpLimit,
        int unresolvedHandoffTurns,
        int cleanRecordMinReviews,
        int cleanRecordMinRating,
        boolean agentRefundsEnabled
) {

    /**
     * Builds the full view of the policy.
     *
     * @param policy stored policy
     * @return the response
     */
    public static RefundPolicyResponse from(RefundPolicy policy) {
        return new RefundPolicyResponse(
                policy.getAutoRefundLimitPercent(),
                policy.getRefundWindowDays(),
                policy.isAllowPartialRefund(),
                policy.getMaxPartialPercent(),
                policy.getCustomerTerms(),
                policy.getRefundFollowUpLimit(),
                policy.getOrderFollowUpLimit(),
                policy.getUnresolvedHandoffTurns(),
                policy.getCleanRecordMinReviews(),
                policy.getCleanRecordMinRating(),
                policy.isAgentRefundsEnabled()
        );
    }
}
