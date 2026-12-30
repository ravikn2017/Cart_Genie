package com.cartgenie.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.cartgenie.config.JwtProperties;
import com.cartgenie.entity.Role;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class JwtServiceTest {

    private JwtService jwtService;

    @BeforeEach
    void setUp() {
        jwtService = JwtTestKeys.service();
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

    @Test
    void agentTokenHasAudienceRoleAndFiveMinuteExpiry() {
        UUID userId = UUID.randomUUID();
        Instant before = Instant.now();
        String token = jwtService.generateAgentToken(userId, "ada@example.com");
        Instant after = Instant.now();

        assertEquals("ada@example.com", jwtService.extractEmail(token));
        assertEquals(Role.AGENT, jwtService.extractRole(token));
        assertEquals(userId.toString(), jwtService.extractUserId(token));
        assertEquals("refund-mcp", jwtService.extractAudience(token));
        assertTrue(jwtService.isAgentTokenAllowed(token, userId));
        Instant expiry = jwtService.agentTokenExpiresAt();
        assertTrue(!expiry.isBefore(before.plusSeconds(299)));
        assertTrue(!expiry.isAfter(after.plusSeconds(301)));
    }

    @Test
    void hs256TokenSignedWithTheOldSecretIsRefused() {
        SecretKey secret = Keys.hmacShaKeyFor("cartgenie-local-dev-jwt-secret-key-32b".getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now();
        String token = Jwts.builder()
                .subject("ada@example.com")
                .claim("userId", UUID.randomUUID().toString())
                .claim("role", "CUSTOMER")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(900)))
                .signWith(secret)
                .compact();

        assertThrows(JwtException.class, () -> jwtService.extractEmail(token));
    }

    @Test
    void tokenSignedWithADifferentPrivateKeyIsRefused() {
        JwtService other = new JwtService(
                JwtTestKeys.OTHER_PRIVATE,
                JwtTestKeys.OTHER_PUBLIC,
                new JwtProperties("unused", "unused", 15, 7)
        );
        String token = other.generateAccessToken(UUID.randomUUID(), "ada@example.com", Role.CUSTOMER);

        assertThrows(JwtException.class, () -> jwtService.extractEmail(token));
    }

    @Test
    void missingKeyPathStopsStartup() {
        assertThrows(
                IllegalStateException.class,
                () -> new JwtService(new JwtProperties("", "", 15, 7))
        );
    }
}
