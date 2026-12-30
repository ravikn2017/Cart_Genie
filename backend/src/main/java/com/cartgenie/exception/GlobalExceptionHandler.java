package com.cartgenie.exception;

import com.cartgenie.dto.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Turns exceptions from the controllers and services into the shared JSON error body. */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Handles an unknown, used or expired refresh token.
     *
     * @param ex the exception
     * @param request current request
     * @return a 401 response
     */
    @ExceptionHandler(InvalidRefreshTokenException.class)
    public ResponseEntity<ErrorResponse> handleInvalidRefreshToken(
            InvalidRefreshTokenException ex,
            HttpServletRequest request
    ) {
        return build(HttpStatus.UNAUTHORIZED, ex.getMessage(), request);
    }

    /**
     * Handles a failed login. The message does not say whether the email or the password was wrong.
     *
     * @param request current request
     * @return a 401 response
     */
    @ExceptionHandler(BadCredentialsException.class)
    public ResponseEntity<ErrorResponse> handleBadCredentials(HttpServletRequest request) {
        return build(HttpStatus.UNAUTHORIZED, "Invalid email or password", request);
    }

    /**
     * Handles a call that needs a signed-in user when there is none.
     *
     * @param request current request
     * @return a 401 response
     */
    @ExceptionHandler(UsernameNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleUsernameNotFound(HttpServletRequest request) {
        return build(HttpStatus.UNAUTHORIZED, "Authentication required", request);
    }

    /**
     * Handles a refused action. Only our own exception's message is shown to the client.
     *
     * @param ex the exception
     * @param request current request
     * @return a 403 response
     */
    @ExceptionHandler({ForbiddenException.class, AccessDeniedException.class})
    public ResponseEntity<ErrorResponse> handleForbidden(RuntimeException ex, HttpServletRequest request) {
        String message = ex instanceof ForbiddenException ? ex.getMessage() : "Access denied";
        return build(HttpStatus.FORBIDDEN, message, request);
    }

    /**
     * Handles a refund the assistant tried while the kill switch is off.
     *
     * @param ex the exception
     * @param request current request
     * @return a 403 response with code {@code AGENT_REFUNDS_OFF}
     */
    @ExceptionHandler(AgentRefundsOffException.class)
    public ResponseEntity<ErrorResponse> handleAgentRefundsOff(
            AgentRefundsOffException ex,
            HttpServletRequest request
    ) {
        return ResponseEntity.status(HttpStatus.FORBIDDEN).body(
                ErrorResponse.of(
                        HttpStatus.FORBIDDEN,
                        ex.getMessage(),
                        request.getRequestURI(),
                        AgentRefundsOffException.CODE
                )
        );
    }

    /**
     * Handles a missing record.
     *
     * @param ex the exception
     * @param request current request
     * @return a 404 response
     */
    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(NotFoundException ex, HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, ex.getMessage(), request);
    }

    /**
     * Handles a URL that no endpoint serves.
     *
     * @param request current request
     * @return a 404 response
     */
    @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
    public ResponseEntity<ErrorResponse> handleUnknownPath(HttpServletRequest request) {
        return build(HttpStatus.NOT_FOUND, "No endpoint matches this path", request);
    }

    /**
     * Handles a signup with an email that is already registered.
     *
     * @param ex the exception
     * @param request current request
     * @return a 409 response
     */
    @ExceptionHandler(EmailAlreadyExistsException.class)
    public ResponseEntity<ErrorResponse> handleEmailAlreadyExists(
            EmailAlreadyExistsException ex,
            HttpServletRequest request
    ) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), request);
    }

    /**
     * Handles a flight record that is already saved.
     *
     * @param ex the exception
     * @param request current request
     * @return a 409 response
     */
    @ExceptionHandler(DuplicateAgentTurnException.class)
    public ResponseEntity<ErrorResponse> handleDuplicateAgentTurn(
            DuplicateAgentTurnException ex,
            HttpServletRequest request
    ) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), request);
    }

    /**
     * Handles requests that conflict with the current balance, stock, order status or existing
     * rows.
     *
     * @param ex the exception
     * @param request current request
     * @return a 409 response
     */
    @ExceptionHandler({
            InsufficientBalanceException.class,
            InsufficientStockException.class,
            InvalidOrderStateException.class,
            DuplicateReviewException.class,
            DuplicateSkuException.class
    })
    public ResponseEntity<ErrorResponse> handleConflict(RuntimeException ex, HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, ex.getMessage(), request);
    }

    /**
     * Handles a database constraint failure, such as two requests creating the same row at once.
     * The constraint name is not shown to the client.
     *
     * @param request current request
     * @return a 409 response
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrity(HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "Request conflicts with existing data", request);
    }

    /**
     * Handles an update that lost to another request on the same versioned row. The client can
     * retry.
     *
     * @param request current request
     * @return a 409 response
     */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> handleOptimisticLock(HttpServletRequest request) {
        return build(HttpStatus.CONFLICT, "The record was updated by someone else. Retry.", request);
    }

    /**
     * Handles a request that breaks a business rule.
     *
     * @param ex the exception
     * @param request current request
     * @return a 400 response
     */
    @ExceptionHandler(BadRequestException.class)
    public ResponseEntity<ErrorResponse> handleBadRequest(BadRequestException ex, HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage(), request);
    }

    /**
     * Handles failed field validation. Only one field error is returned, even if several fail.
     *
     * @param ex the exception
     * @param request current request
     * @return a 400 response
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        FieldError fieldError = ex.getBindingResult().getFieldError();
        String message = fieldError != null && fieldError.getDefaultMessage() != null
                ? fieldError.getDefaultMessage()
                : "Validation failed";
        return build(HttpStatus.BAD_REQUEST, message, request);
    }

    /**
     * Handles a path or query value of the wrong type, such as an id that is not a UUID.
     *
     * @param ex the exception
     * @param request current request
     * @return a 400 response
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ErrorResponse> handleTypeMismatch(
            MethodArgumentTypeMismatchException ex,
            HttpServletRequest request
    ) {
        return build(HttpStatus.BAD_REQUEST, "Invalid " + ex.getName(), request);
    }

    /**
     * Handles a body that is missing or is not valid JSON for the request type.
     *
     * @param request current request
     * @return a 400 response
     */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ErrorResponse> handleUnreadable(HttpServletRequest request) {
        return build(HttpStatus.BAD_REQUEST, "Malformed JSON request", request);
    }

    /**
     * Handles everything else. The error is logged in full, and the client gets a generic message.
     *
     * @param ex the exception
     * @param request current request
     * @return a 500 response
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneric(Exception ex, HttpServletRequest request) {
        log.error("Unhandled error on {}", request.getRequestURI(), ex);
        return build(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected error occurred", request);
    }

    private ResponseEntity<ErrorResponse> build(HttpStatus status, String message, HttpServletRequest request) {
        return ResponseEntity.status(status).body(ErrorResponse.of(status, message, request.getRequestURI()));
    }
}
