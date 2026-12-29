package com.cartgenie.security;

import com.cartgenie.config.JwtProperties;
import com.cartgenie.entity.Role;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.converter.RsaKeyConverters;
import org.springframework.stereotype.Service;

/**
 * Creates and reads the signed access tokens, and creates and hashes refresh tokens.
 *
 * <p>Methods that read a token check its signature and expiry first. They throw
 * {@link io.jsonwebtoken.JwtException JwtException} when either check fails.
 */
@Service
public class JwtService {

    /** Lifetime of an AGENT token. Five minutes is enough to file one refund. */
    public static final long AGENT_TOKEN_SECONDS = 300;
    /** Audience required on every AGENT token. */
    public static final String AGENT_AUDIENCE = "refund-mcp";

    private final JwtProperties jwtProperties;
    private final PrivateKey privateKey;
    private final PublicKey publicKey;

    @Autowired
    public JwtService(JwtProperties jwtProperties) {
        this.jwtProperties = jwtProperties;
        this.privateKey = loadPrivateKey(jwtProperties.privateKeyPath());
        this.publicKey = loadPublicKey(jwtProperties.publicKeyPath());
    }

    /**
     * Builds a service from keys already in memory. Tests use this so they do not read the real
     * key files.
     *
     * @param privateKey signing key
     * @param publicKey checking key
     * @param jwtProperties expiry settings. The key paths are ignored
     */
    public JwtService(PrivateKey privateKey, PublicKey publicKey, JwtProperties jwtProperties) {
        this.jwtProperties = jwtProperties;
        this.privateKey = privateKey;
        this.publicKey = publicKey;
    }

    /**
     * Creates a signed access token with the email as subject.
     *
     * @param userId user id stored in the {@code userId} claim
     * @param email email stored as the subject
     * @param role role stored in the {@code role} claim
     * @return the signed JWT
     */
    public String generateAccessToken(UUID userId, String email, Role role) {
        Instant now = Instant.now();
        Instant expiry = now.plusSeconds(jwtProperties.accessTokenExpirationMinutes() * 60);

        return Jwts.builder()
                .subject(email)
                .claim("userId", userId.toString())
                .claim("role", role.name())
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(privateKey, Jwts.SIG.RS256)
                .compact();
    }

    /**
     * Creates a 5-minute AGENT token for the customer named on the login token.
     *
     * @param userId customer id stored in the {@code userId} claim
     * @param email customer email stored as the subject
     * @return the signed JWT
     */
    public String generateAgentToken(UUID userId, String email) {
        Instant now = Instant.now();
        Instant expiry = now.plusSeconds(AGENT_TOKEN_SECONDS);
        return Jwts.builder()
                .subject(email)
                .claim("userId", userId.toString())
                .claim("role", Role.AGENT.name())
                .audience().add(AGENT_AUDIENCE).and()
                .issuedAt(Date.from(now))
                .expiration(Date.from(expiry))
                .signWith(privateKey, Jwts.SIG.RS256)
                .compact();
    }

    /**
     * Works out when an AGENT token issued now will expire.
     *
     * @return the expiry time
     */
    public Instant agentTokenExpiresAt() {
        return Instant.now().plusSeconds(AGENT_TOKEN_SECONDS);
    }

    /**
     * Creates a random refresh token. It is not a JWT and holds no user data.
     *
     * @return the raw token to give to the client
     */
    public String generateRefreshToken() {
        return UUID.randomUUID() + "." + UUID.randomUUID();
    }

    /**
     * Works out when a refresh token issued now will expire.
     *
     * @return the expiry time
     */
    public Instant refreshTokenExpiresAt() {
        return Instant.now().plusSeconds(jwtProperties.refreshTokenExpirationDays() * 24 * 60 * 60);
    }

    /**
     * Hashes a refresh token for storage and lookup, so a leaked table does not expose usable
     * tokens.
     *
     * @param token raw refresh token
     * @return the SHA-256 hash as lowercase hex
     * @throws IllegalStateException if the JVM has no SHA-256 support
     */
    public String hashToken(String token) {
        try {
            // Refresh tokens are long and random, so a fast hash is enough. Passwords still use
            // BCrypt.
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm not available", ex);
        }
    }

    /**
     * Reads the subject of a token.
     *
     * @param token signed JWT
     * @return the email, or null when the token has no subject
     * @throws io.jsonwebtoken.JwtException if the token is invalid or expired
     */
    public String extractEmail(String token) {
        return parseClaims(token).getSubject();
    }

    /**
     * Reads the role on a token.
     *
     * @param token signed JWT
     * @return the role, or null when the claim is missing
     * @throws io.jsonwebtoken.JwtException if the token is invalid or expired
     * @throws IllegalArgumentException if the claim is not a known role
     */
    public Role extractRole(String token) {
        Object role = parseClaims(token).get("role");
        if (role == null) {
            return null;
        }
        return Role.valueOf(role.toString());
    }

    /**
     * Reads the user id on a token.
     *
     * @param token signed JWT
     * @return the user id as text, or null when the claim is missing
     * @throws io.jsonwebtoken.JwtException if the token is invalid or expired
     */
    public String extractUserId(String token) {
        Object userId = parseClaims(token).get("userId");
        return userId == null ? null : userId.toString();
    }

    /**
     * Reads the first audience on a token.
     *
     * @param token signed JWT
     * @return the audience, or null when none is set
     * @throws io.jsonwebtoken.JwtException if the token is invalid or expired
     */
    public String extractAudience(String token) {
        Object audience = parseClaims(token).getAudience();
        // JJWT 0.12 returns a set. The branches below cover a plain string value.
        if (audience instanceof Collection<?> values) {
            return values.isEmpty() ? null : String.valueOf(values.iterator().next());
        }
        if (audience != null) {
            return audience.toString();
        }
        Object raw = parseClaims(token).get("aud");
        return raw == null ? null : raw.toString();
    }

    /**
     * Checks that a token belongs to the given email and has not expired.
     *
     * @param token signed JWT
     * @param email email of the loaded user
     * @return true when the subject matches and the token is still valid
     * @throws io.jsonwebtoken.JwtException if the token is invalid or expired
     */
    public boolean isTokenValid(String token, String email) {
        Claims claims = parseClaims(token);
        return claims.getSubject().equalsIgnoreCase(email) && claims.getExpiration().after(new Date());
    }

    /**
     * Applies extra checks to AGENT tokens. Java issues these for one customer, so the audience
     * must be {@code refund-mcp} and the user id must match the loaded user. Tokens with any other
     * role pass.
     *
     * @param token signed JWT
     * @param loadedUserId id of the user found by the token's email
     * @return true when the token is not an AGENT token, or is a valid one
     * @throws io.jsonwebtoken.JwtException if the token is invalid or expired
     */
    public boolean isAgentTokenAllowed(String token, UUID loadedUserId) {
        if (extractRole(token) != Role.AGENT) {
            return true;
        }
        String audience = extractAudience(token);
        String userId = extractUserId(token);
        return AGENT_AUDIENCE.equals(audience)
                && userId != null
                && loadedUserId != null
                && loadedUserId.toString().equals(userId);
    }

    private Claims parseClaims(String token) {
        return Jwts.parser()
                .verifyWith(publicKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
    }

    private static PrivateKey loadPrivateKey(String path) {
        Path file = requireKeyFile(path, "JWT_PRIVATE_KEY_PATH");
        try (InputStream in = Files.newInputStream(file)) {
            PrivateKey key = RsaKeyConverters.pkcs8().convert(in);
            if (key == null) {
                throw new IllegalStateException("JWT private key could not be read. Use a PKCS#8 PEM (BEGIN PRIVATE KEY).");
            }
            return key;
        } catch (IOException | RuntimeException ex) {
            throw new IllegalStateException(
                    "JWT private key could not be read. Use a PKCS#8 PEM (BEGIN PRIVATE KEY).",
                    ex
            );
        }
    }

    private static PublicKey loadPublicKey(String path) {
        Path file = requireKeyFile(path, "JWT_PUBLIC_KEY_PATH");
        try (InputStream in = Files.newInputStream(file)) {
            PublicKey key = RsaKeyConverters.x509().convert(in);
            if (key == null) {
                throw new IllegalStateException("JWT public key could not be read. Use an X.509 PEM (BEGIN PUBLIC KEY).");
            }
            return key;
        } catch (IOException | RuntimeException ex) {
            throw new IllegalStateException(
                    "JWT public key could not be read. Use an X.509 PEM (BEGIN PUBLIC KEY).",
                    ex
            );
        }
    }

    private static Path requireKeyFile(String path, String setting) {
        if (path == null || path.isBlank()) {
            throw new IllegalStateException(setting + " is required");
        }
        Path file = Path.of(path.trim());
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException(setting + " file is missing: " + file);
        }
        return file;
    }
}
