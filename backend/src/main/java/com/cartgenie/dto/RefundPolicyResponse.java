package com.cartgenie.dto;

import com.cartgenie.entity.RefundPolicy;

public record RefundPolicyResponse(
        int autoRefundLimitPercent,
        int refundWindowDays,
        boolean allowPartialRefund,
        int maxPartialPercent,
        String customerTerms,
        int refundFollowUpLimit,
        int orderFollowUpLimit
) {

    public static RefundPolicyResponse from(RefundPolicy policy) {
        return new RefundPolicyResponse(
                policy.getAutoRefundLimitPercent(),
                policy.getRefundWindowDays(),
                policy.isAllowPartialRefund(),
                policy.getMaxPartialPercent(),
                policy.getCustomerTerms(),
                policy.getRefundFollowUpLimit(),
                policy.getOrderFollowUpLimit()
        );
    }
}
