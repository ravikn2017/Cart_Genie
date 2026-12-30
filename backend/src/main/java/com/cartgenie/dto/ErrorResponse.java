package com.cartgenie.dto;

import java.time.Instant;
import org.springframework.http.HttpStatus;

/**
 * Error body shared by every failed request.
 *
 * @param timestamp when the error happened
 * @param status HTTP status code
 * @param error HTTP status name
 * @param message text that is safe to show to the client
 * @param path requested path
 * @param code optional machine code, such as {@code AGENT_REFUNDS_OFF}. Null on other errors
 */
public record ErrorResponse(
        Instant timestamp,
        int status,
        String error,
        String message,
        String path,
        String code
) {

    /**
     * Builds an error body stamped with the current time.
     *
     * @param status HTTP status
     * @param message text for the client
     * @param path requested path
     * @return the error body
     */
    public static ErrorResponse of(HttpStatus status, String message, String path) {
        return of(status, message, path, null);
    }

    /**
     * Builds an error body with an optional machine code.
     *
     * @param status HTTP status
     * @param message text for the client
     * @param path requested path
     * @param code machine code, or null
     * @return the error body
     */
    public static ErrorResponse of(HttpStatus status, String message, String path, String code) {
        return new ErrorResponse(
                Instant.now(),
                status.value(),
                status.getReasonPhrase(),
                message,
                path,
                code
        );
    }
}
