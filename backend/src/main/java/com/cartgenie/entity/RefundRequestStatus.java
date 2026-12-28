package com.cartgenie.entity;

/**
 * Stages of a refund request. The database checks these names, so a new value needs a migration.
 */
public enum RefundRequestStatus {
    /** Approved by staff, and the money was returned. */
    APPROVED,
    /** Filed by the assistant and waiting for staff. No money has moved. */
    PENDING_APPROVAL,
    /** Approved by the policy limit without staff, and the money was returned. */
    AUTO_APPROVED,
    /** Refused by staff. No money moved, and a new request may be filed. */
    REJECTED
}
