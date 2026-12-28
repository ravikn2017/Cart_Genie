package com.cartgenie.exception;

/** The request breaks a business rule that field validation does not cover. Returned as 400. */
public class BadRequestException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message text returned to the client
     */
    public BadRequestException(String message) {
        super(message);
    }
}
