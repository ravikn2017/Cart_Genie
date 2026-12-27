package com.cartgenie.dto;

import com.cartgenie.entity.RefundPolicy;

public record PublicRefundPolicyResponse(
        int refundWindowDays,
        boolean allowPartialRefund,
        int maxPartialPercent,
        String customerTerms,
        int refundFollowUpLimit,
        int orderFollowUpLimit
) {

    public static PublicRefundPolicyResponse from(RefundPolicy policy) {
        return new PublicRefundPolicyResponse(
                policy.getRefundWindowDays(),
                policy.isAllowPartialRefund(),
                policy.getMaxPartialPercent(),
                policy.getCustomerTerms(),
                policy.getRefundFollowUpLimit(),
                policy.getOrderFollowUpLimit()
        );
    }
}
