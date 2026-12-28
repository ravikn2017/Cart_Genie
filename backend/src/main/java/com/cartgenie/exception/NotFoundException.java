package com.cartgenie.exception;

/**
 * The record does not exist, or belongs to another customer and must not be revealed. Returned as
 * 404.
 */
public class NotFoundException extends RuntimeException {

    /**
     * Creates the exception.
     *
     * @param message text returned to the client
     */
    public NotFoundException(String message) {
        super(message);
    }
}
