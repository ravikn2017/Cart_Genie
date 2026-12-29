package com.cartgenie.controller;

import com.cartgenie.dto.AgentTokenResponse;
import com.cartgenie.dto.AuthResponse;
import com.cartgenie.dto.LoginRequest;
import com.cartgenie.dto.RefreshTokenRequest;
import com.cartgenie.dto.RegisterRequest;
import com.cartgenie.dto.UserResponse;
import com.cartgenie.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Endpoints for signup, login, token refresh, logout and the caller's profile. */
@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "Auth")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    /**
     * Registers a customer, credits their wallet and signs them in.
     *
     * @param request signup details
     * @return tokens and profile, with status 201
     * @throws com.cartgenie.exception.EmailAlreadyExistsException if the email is taken
     */
    @PostMapping("/register")
    @SecurityRequirements
    @Operation(summary = "Register a customer and seed $500 from the opening float")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    /**
     * Logs a user in.
     *
     * @param request login details
     * @return tokens and profile
     * @throws org.springframework.security.authentication.BadCredentialsException if the email or
     *     password is wrong
     */
    @PostMapping("/login")
    @SecurityRequirements
    @Operation(summary = "Log in and receive an access token and a refresh token")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(authService.login(request));
    }

    /**
     * Swaps a refresh token for a new pair. The old token stops working.
     *
     * @param request refresh token to swap
     * @return new tokens and profile
     * @throws com.cartgenie.exception.InvalidRefreshTokenException if the token is unknown, already
     *     used or expired
     */
    @PostMapping("/refresh")
    @SecurityRequirements
    @Operation(summary = "Rotate the refresh token and issue a new access token")
    public ResponseEntity<AuthResponse> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(authService.refresh(request));
    }

    /**
     * Issues a 5-minute AGENT token. The customer JWT names the refund. The exchange key proves
     * the assistant is asking. There is no request body.
     *
     * @param exchangeKey service key from {@code X-Agent-Exchange-Key}
     * @return the AGENT token and its expiry
     */
    @PostMapping("/agent-token")
    @PreAuthorize("isAuthenticated()")
    @Operation(summary = "Issue a 5-minute AGENT token for the signed-in customer")
    public AgentTokenResponse agentToken(
            @RequestHeader(value = "X-Agent-Exchange-Key", required = false) String exchangeKey
    ) {
        return authService.issueAgentToken(exchangeKey);
    }

    /**
     * Returns the caller's profile, with the role from the access token.
     *
     * @return the caller's profile
     */
    @GetMapping("/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Read the caller on this access token")
    public UserResponse me() {
        return authService.me();
    }

    /**
     * Deletes the given refresh token.
     *
     * @param request refresh token to delete
     * @return an empty response with status 204, also when the token was already gone
     * @throws com.cartgenie.exception.ForbiddenException if the token belongs to another user
     */
    @PostMapping("/logout")
    @PreAuthorize("hasRole('CUSTOMER')")
    @Operation(summary = "Delete the presented refresh token")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshTokenRequest request) {
        authService.logout(request);
        return ResponseEntity.noContent().build();
    }
}
