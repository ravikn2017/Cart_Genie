package com.cartgenie.exception;

/** The refresh token is unknown, already used or expired. Returned as 401. */
public class InvalidRefreshTokenException extends RuntimeException {

    public InvalidRefreshTokenException() {
        super("Invalid or expired refresh token");
    }
}
