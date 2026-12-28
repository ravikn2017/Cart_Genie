package com.cartgenie.entity;

/** Who owns an account. */
public enum AccountKind {
    /** Owned by the shop and found by its code. */
    PLATFORM,
    /** Owned by one user. Staff users have one too. */
    CUSTOMER
}
