package com.cartgenie.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

class AgentRecorderFilterTest {

    private final AgentRecorderFilter filter = new AgentRecorderFilter(
            "recorder-secret",
            new ObjectMapper().findAndRegisterModules()
    );

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void matchingKeyOnRecordPostGrantsRecorderAuthority() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/agent-turns");
        request.addHeader(AgentRecorderFilter.HEADER, "recorder-secret");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
        };

        filter.doFilter(request, response, chain);

        assertEquals(200, response.getStatus());
        assertEquals(
                AgentRecorderFilter.AUTHORITY,
                SecurityContextHolder.getContext().getAuthentication().getAuthorities().iterator().next().getAuthority()
        );
    }

    @Test
    void wrongKeyOnRecordPostIsRefused() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/agent-turns");
        request.addHeader(AgentRecorderFilter.HEADER, "wrong-secret");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            throw new AssertionError("chain should not run");
        };

        filter.doFilter(request, response, chain);

        assertEquals(401, response.getStatus());
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void blankConfiguredKeyRefusesEveryRecordPost() throws Exception {
        AgentRecorderFilter blank = new AgentRecorderFilter("  ", new ObjectMapper().findAndRegisterModules());
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/v1/agent-turns");
        request.addHeader(AgentRecorderFilter.HEADER, "recorder-secret");
        MockHttpServletResponse response = new MockHttpServletResponse();

        blank.doFilter(request, response, (req, res) -> {
            throw new AssertionError("chain should not run");
        });

        assertEquals(401, response.getStatus());
    }

    @Test
    void recorderKeyDoesNotAuthenticateOtherAddresses() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/audit-logs");
        request.addHeader(AgentRecorderFilter.HEADER, "recorder-secret");
        MockHttpServletResponse response = new MockHttpServletResponse();
        boolean[] chained = {false};

        filter.doFilter(request, response, (req, res) -> chained[0] = true);

        assertTrue(chained[0]);
        assertNull(SecurityContextHolder.getContext().getAuthentication());
    }

    @Test
    void keysMatchUsesConstantTimeCompare() {
        assertTrue(AgentRecorderFilter.keysMatch("same-key", "same-key"));
        assertFalse(AgentRecorderFilter.keysMatch("short", "longer-key"));
        assertFalse(AgentRecorderFilter.keysMatch("other-key", "same-key"));
    }
}
