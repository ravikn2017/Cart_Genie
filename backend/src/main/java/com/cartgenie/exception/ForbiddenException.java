package com.cartgenie.exception;

/** The caller is signed in but may not do this. Returned as 403. */
public class ForbiddenException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message text returned to the client
     */
    public ForbiddenException(String message) {
        super(message);
    }
}
