package com.cartgenie.entity;

/** What a user, or a token, is allowed to do. */
public enum Role {
    /** Shops with their own cart, orders and wallet. Every signup gets this role. */
    CUSTOMER,
    /** Manages inventory and refunds, and can do everything a customer can. */
    STORE_MANAGER,
    /** Manages users, balances, audit logs and policy, and can do everything a manager can. */
    ADMIN,
    /**
     * Used only on the assistant's short-lived tokens. It is outside the role hierarchy and cannot
     * be assigned to a user.
     */
    AGENT
}
