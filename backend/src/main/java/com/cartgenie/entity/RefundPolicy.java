package com.cartgenie.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

/**
 * Refund rules for the shopping assistant, held in a single row. Staff refunds do not use them.
 */
@Entity
@Table(name = "refund_policy")
public class RefundPolicy {

    /** Id of the only row. The database rejects any other id. */
    public static final short SINGLETON_ID = 1;

    @Id
    private Short id;

    /**
     * Largest refund approved without staff, as a percent of the item value. Zero sends every agent
     * refund to a manager.
     */
    @Column(name = "auto_refund_limit_percent", nullable = false)
    private int autoRefundLimitPercent;

    /** Days after the order was placed in which an agent refund is accepted. */
    @Column(name = "refund_window_days", nullable = false)
    private int refundWindowDays;

    @Column(name = "allow_partial_refund", nullable = false)
    private boolean allowPartialRefund;

    /** Largest partial refund, as a percent of the line total. */
    @Column(name = "max_partial_percent", nullable = false)
    private int maxPartialPercent;

    /** Refund terms shown to customers. */
    @Column(name = "customer_terms", nullable = false, length = 4000)
    private String customerTerms;

    /** Follow-up limit for refund chats. The Python agent applies it, not this API. */
    @Column(name = "refund_follow_up_limit", nullable = false)
    private int refundFollowUpLimit;

    /** Follow-up limit for order chats. The Python agent applies it, not this API. */
    @Column(name = "order_follow_up_limit", nullable = false)
    private int orderFollowUpLimit;

    /**
     * Unanswered chat turns in a row before the assistant hands off to a person. The Python agent
     * applies it, not this API.
     */
    @Column(name = "unresolved_handoff_turns", nullable = false)
    private int unresolvedHandoffTurns;

    /** Reviews a product needs before its record can count as clean. Zero switches the rule off. */
    @Column(name = "clean_record_min_reviews", nullable = false)
    private int cleanRecordMinReviews;

    /** Lowest rating a product with a clean record may have. */
    @Column(name = "clean_record_min_rating", nullable = false)
    private int cleanRecordMinRating;

    /** When false, Java issues no AGENT token and files no agent refund. Staff refunds ignore it. */
    @Column(name = "agent_refunds_enabled", nullable = false)
    private boolean agentRefundsEnabled;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private Integer version;

    @PrePersist
    @PreUpdate
    void touch() {
        updatedAt = Instant.now();
    }

    public Short getId() {
        return id;
    }

    public void setId(Short id) {
        this.id = id;
    }

    public int getAutoRefundLimitPercent() {
        return autoRefundLimitPercent;
    }

    public void setAutoRefundLimitPercent(int autoRefundLimitPercent) {
        this.autoRefundLimitPercent = autoRefundLimitPercent;
    }

    public int getRefundWindowDays() {
        return refundWindowDays;
    }

    public void setRefundWindowDays(int refundWindowDays) {
        this.refundWindowDays = refundWindowDays;
    }

    public boolean isAllowPartialRefund() {
        return allowPartialRefund;
    }

    public void setAllowPartialRefund(boolean allowPartialRefund) {
        this.allowPartialRefund = allowPartialRefund;
    }

    public int getMaxPartialPercent() {
        return maxPartialPercent;
    }

    public void setMaxPartialPercent(int maxPartialPercent) {
        this.maxPartialPercent = maxPartialPercent;
    }

    public String getCustomerTerms() {
        return customerTerms;
    }

    public void setCustomerTerms(String customerTerms) {
        this.customerTerms = customerTerms;
    }

    public int getRefundFollowUpLimit() {
        return refundFollowUpLimit;
    }

    public void setRefundFollowUpLimit(int refundFollowUpLimit) {
        this.refundFollowUpLimit = refundFollowUpLimit;
    }

    public int getOrderFollowUpLimit() {
        return orderFollowUpLimit;
    }

    public void setOrderFollowUpLimit(int orderFollowUpLimit) {
        this.orderFollowUpLimit = orderFollowUpLimit;
    }

    public int getUnresolvedHandoffTurns() {
        return unresolvedHandoffTurns;
    }

    public void setUnresolvedHandoffTurns(int unresolvedHandoffTurns) {
        this.unresolvedHandoffTurns = unresolvedHandoffTurns;
    }

    public int getCleanRecordMinReviews() {
        return cleanRecordMinReviews;
    }

    public void setCleanRecordMinReviews(int cleanRecordMinReviews) {
        this.cleanRecordMinReviews = cleanRecordMinReviews;
    }

    public int getCleanRecordMinRating() {
        return cleanRecordMinRating;
    }

    public void setCleanRecordMinRating(int cleanRecordMinRating) {
        this.cleanRecordMinRating = cleanRecordMinRating;
    }

    public boolean isAgentRefundsEnabled() {
        return agentRefundsEnabled;
    }

    public void setAgentRefundsEnabled(boolean agentRefundsEnabled) {
        this.agentRefundsEnabled = agentRefundsEnabled;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public Integer getVersion() {
        return version;
    }

    public void setVersion(Integer version) {
        this.version = version;
    }
}
