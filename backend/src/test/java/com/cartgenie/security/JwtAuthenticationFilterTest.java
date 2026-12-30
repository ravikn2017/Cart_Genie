package com.cartgenie.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.when;

import com.cartgenie.entity.Role;
import com.cartgenie.service.CustomUserDetailsService;
import io.jsonwebtoken.Jwts;
import jakarta.servlet.FilterChain;
import java.time.Instant;
import java.util.Date;
import java.util.UUID;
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

    @Mock
    private CustomUserDetailsService userDetailsService;

    @Mock
    private FilterChain filterChain;

    private JwtService jwtService;
    private JwtAuthenticationFilter filter;
    private UUID userId;

    @BeforeEach
    void setUp() {
        jwtService = JwtTestKeys.service();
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
        Instant now = Instant.now();
        var builder = Jwts.builder()
                .subject("ada@example.com")
                .claim("userId", claimUserId)
                .claim("role", "AGENT")
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(300)))
                .signWith(JwtTestKeys.PRIVATE, Jwts.SIG.RS256);
        if (audience != null) {
            builder.audience().add(audience);
        }
        return builder.compact();
    }
}
