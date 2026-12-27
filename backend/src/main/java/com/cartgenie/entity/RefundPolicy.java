package com.cartgenie.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;

@Entity
@Table(name = "refund_policy")
public class RefundPolicy {

    public static final short SINGLETON_ID = 1;

    @Id
    private Short id;

    @Column(name = "auto_refund_limit_percent", nullable = false)
    private int autoRefundLimitPercent;

    @Column(name = "refund_window_days", nullable = false)
    private int refundWindowDays;

    @Column(name = "allow_partial_refund", nullable = false)
    private boolean allowPartialRefund;

    @Column(name = "max_partial_percent", nullable = false)
    private int maxPartialPercent;

    @Column(name = "customer_terms", nullable = false, length = 4000)
    private String customerTerms;

    @Column(name = "refund_follow_up_limit", nullable = false)
    private int refundFollowUpLimit;

    @Column(name = "order_follow_up_limit", nullable = false)
    private int orderFollowUpLimit;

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
