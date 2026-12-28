package com.cartgenie.exception;

/** The email is already registered. Returned as 409. */
public class EmailAlreadyExistsException extends RuntimeException {

    public EmailAlreadyExistsException() {
        super("Email is already registered");
    }
}
