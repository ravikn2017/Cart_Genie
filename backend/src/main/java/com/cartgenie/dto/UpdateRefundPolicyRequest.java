package com.cartgenie.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;

/**
 * Request to change the refund rules. Null fields stay as they are.
 *
 * @param autoRefundLimitPercent 0 to 100. Zero turns automatic refunds off
 * @param refundWindowDays at least 1
 * @param allowPartialRefund whether partial refunds are offered
 * @param maxPartialPercent 1 to 100
 * @param customerTerms 20 to 4000 characters
 * @param refundFollowUpLimit 1 to 20
 * @param orderFollowUpLimit 1 to 20
 * @param unresolvedHandoffTurns 2 to 5
 * @param cleanRecordMinReviews 0 to 100. Zero switches the clean-record rule off
 * @param cleanRecordMinRating 1 to 5
 */
public record UpdateRefundPolicyRequest(
        @Min(value = 0, message = "Auto refund limit percent must be between 0 and 100")
        @Max(value = 100, message = "Auto refund limit percent must be between 0 and 100")
        Integer autoRefundLimitPercent,
        @Min(value = 1, message = "Refund window must be at least 1 day")
        Integer refundWindowDays,
        Boolean allowPartialRefund,
        @Min(value = 1, message = "Max partial percent must be between 1 and 100")
        @Max(value = 100, message = "Max partial percent must be between 1 and 100")
        Integer maxPartialPercent,
        @Size(min = 20, max = 4000, message = "Customer terms must be 20 to 4000 characters")
        String customerTerms,
        @Min(value = 1, message = "Refund follow-up limit must be between 1 and 20")
        @Max(value = 20, message = "Refund follow-up limit must be between 1 and 20")
        Integer refundFollowUpLimit,
        @Min(value = 1, message = "Order follow-up limit must be between 1 and 20")
        @Max(value = 20, message = "Order follow-up limit must be between 1 and 20")
        Integer orderFollowUpLimit,
        @Min(value = 2, message = "Unresolved handoff turns must be between 2 and 5")
        @Max(value = 5, message = "Unresolved handoff turns must be between 2 and 5")
        Integer unresolvedHandoffTurns,
        @Min(value = 0, message = "Clean record reviews must be between 0 and 100")
        @Max(value = 100, message = "Clean record reviews must be between 0 and 100")
        Integer cleanRecordMinReviews,
        @Min(value = 1, message = "Clean record rating must be between 1 and 5")
        @Max(value = 5, message = "Clean record rating must be between 1 and 5")
        Integer cleanRecordMinRating
) {
}
