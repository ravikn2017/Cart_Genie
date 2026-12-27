package com.cartgenie.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cartgenie.config.JwtProperties;
import com.cartgenie.entity.Role;
import io.jsonwebtoken.JwtException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(new JwtProperties("cartgenie-local-dev-jwt-secret-key-32b", 15, 7));
    }

    @Test
    void accessTokenRoundTripsTheSubject() {
        UUID userId = UUID.randomUUID();
        String token = jwtService.generateAccessToken(userId, "ada@example.com", Role.CUSTOMER);

        assertEquals("ada@example.com", jwtService.extractEmail(token));
        assertEquals(Role.CUSTOMER, jwtService.extractRole(token));
        assertTrue(jwtService.isTokenValid(token, "ada@example.com"));
        assertFalse(jwtService.isTokenValid(token, "other@example.com"));
    }

    @Test
    void refreshTokenExpiryIsAboutSevenDays() {
        Instant expiry = jwtService.refreshTokenExpiresAt();
        assertTrue(expiry.isAfter(Instant.now().plus(6, ChronoUnit.DAYS)));
        assertTrue(expiry.isBefore(Instant.now().plus(8, ChronoUnit.DAYS)));
    }

    @Test
    void hashTokenIsStableSha256Hex() {
        String hash = jwtService.hashToken("refresh-token");
        assertEquals(64, hash.length());
        assertEquals(hash, jwtService.hashToken("refresh-token"));
        assertNotEquals(hash, jwtService.hashToken("other-token"));
    }

    @Test
    void malformedTokenIsRejected() {
        assertThrows(JwtException.class, () -> jwtService.isTokenValid("not-a-jwt", "ada@example.com"));
    }

    @Test
    void customerTokenDoesNotNeedAnAudience() {
        UUID userId = UUID.randomUUID();
        String token = jwtService.generateAccessToken(userId, "ada@example.com", Role.CUSTOMER);

        assertTrue(jwtService.isAgentTokenAllowed(token, userId));
    }
}
