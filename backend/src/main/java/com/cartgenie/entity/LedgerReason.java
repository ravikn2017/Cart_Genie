package com.cartgenie.entity;

/** Why money moved. The database checks these names, so a new value also needs a migration. */
public enum LedgerReason {
    /** Signup credit from the opening float to a new user. */
    SEED,
    /** Order payment from the customer to platform cash. */
    PAYMENT,
    /** Full or partial refund from platform cash to the customer. */
    REFUND,
    /** Dummy funds a user added from the opening float. */
    TOP_UP
}
