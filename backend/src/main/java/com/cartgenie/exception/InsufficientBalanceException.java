package com.cartgenie.exception;

/** The paying account does not hold enough money for a transfer. Returned as 409. */
public class InsufficientBalanceException extends RuntimeException {

    public InsufficientBalanceException() {
        super("Insufficient balance");
    }
}
