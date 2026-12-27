package com.cartgenie.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

import com.cartgenie.config.JwtProperties;
import com.cartgenie.entity.Role;
import com.cartgenie.service.CustomUserDetailsService;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.FilterChain;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

@ExtendWith(MockitoExtension.class)
class JwtAuthenticationFilterTest {

    private static final String SECRET = "cartgenie-local-dev-jwt-secret-key-32b";

    @Mock
    private CustomUserDetailsService userDetailsService;

    @Mock
    private FilterChain filterChain;

    private JwtService jwtService;
    private JwtAuthenticationFilter filter;
    private UUID userId;

    @BeforeEach
    void setUp() {
        jwtService = new JwtService(new JwtProperties(SECRET, 15, 7));
        filter = new JwtAuthenticationFilter(jwtService, userDetailsService);
        userId = UUID.randomUUID();
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void agentTokenWithAudienceAndMatchingUserIdIsAccepted() throws Exception {
        stubCustomer();
        String token = agentToken("refund-mcp", userId.toString());

        filter.doFilter(request(token), new MockHttpServletResponse(), filterChain);

        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
        CartGenieUserDetails principal = (CartGenieUserDetails) SecurityContextHolder.getContext()
                .getAuthentication()
                .getPrincipal();
        assertEquals(Role.AGENT, principal.getRole());
    }

    @Test
    void agentTokenWithNoAudienceIsRefused() throws Exception {
        stubCustomer();
        String token = agentToken(null, userId.toString());

        filter.doFilter(request(token), new MockHttpServletResponse(), filterChain);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void agentTokenWithWrongAudienceIsRefused() throws Exception {
        stubCustomer();
        String token = agentToken("other-audience", userId.toString());

        filter.doFilter(request(token), new MockHttpServletResponse(), filterChain);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void agentTokenWhoseUserIdDoesNotMatchTheLoadedUserIsRefused() throws Exception {
        stubCustomer();
        String token = agentToken("refund-mcp", UUID.randomUUID().toString());

        filter.doFilter(request(token), new MockHttpServletResponse(), filterChain);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void customerLoginStillWorksWithoutAnAudience() throws Exception {
        stubCustomer();
        String token = jwtService.generateAccessToken(userId, "ada@example.com", Role.CUSTOMER);

        filter.doFilter(request(token), new MockHttpServletResponse(), filterChain);

        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
        CartGenieUserDetails principal = (CartGenieUserDetails) SecurityContextHolder.getContext()
                .getAuthentication()
                .getPrincipal();
        assertEquals(Role.CUSTOMER, principal.getRole());
    }

    private void stubCustomer() {
        when(userDetailsService.loadUserByUsername("ada@example.com")).thenReturn(
                new CartGenieUserDetails(userId, "ada@example.com", "hash", "Ada", Role.CUSTOMER)
        );
    }

    private MockHttpServletRequest request(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("Authorization", "Bearer " + token);
        return request;
    }

    private String agentToken(String audience, String claimUserId) {
        SecretKey key = Keys.hmacShaKeyFor(SECRET.getBytes(StandardCharsets.UTF_8));
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .subject("ada@example.com")
                .claim("userId", claimUserId)
                .claim("role", "AGENT")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(300)))
                .signWith(key);
        if (audience != null) {
            builder.audience().add(audience);
        }
        return builder.compact();
    }
}
