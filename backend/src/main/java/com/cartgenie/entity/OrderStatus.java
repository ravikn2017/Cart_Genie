package com.cartgenie.entity;

/** Stages of an order. The database checks these names, so a new value also needs a migration. */
public enum OrderStatus {
    /** Placed and holding stock, but not paid. */
    PENDING_PAYMENT,
    /** Paid. This is the only status that can be refunded. */
    PAID,
    /**
     * Part of one line was refunded and the customer keeps the item. No further refund is allowed.
     */
    PARTIALLY_REFUNDED,
    /** Cancelled before payment, with the stock returned. */
    CANCELLED,
    /** Refunded in full, with the stock returned. */
    REFUNDED
}
