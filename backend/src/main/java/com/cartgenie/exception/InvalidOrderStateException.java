package com.cartgenie.exception;

/** An order or refund request is in the wrong status for the action. Returned as 409. */
public class InvalidOrderStateException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message text returned to the client
     */
    public InvalidOrderStateException(String message) {
        super(message);
    }
}
