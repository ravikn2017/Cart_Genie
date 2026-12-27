package com.cartgenie.config;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ScalarAuthBridgeFilterTest {

    private final ScalarAuthBridgeFilter filter = new ScalarAuthBridgeFilter();

    @Test
    void scalarPageLoadsTheAuthBridgeBeforeTheCatalogScript() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/scalar");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> {
            res.setContentType("text/html;charset=UTF-8");
            res.getWriter().write("<html><body><script src=\"scalar/scalar.js\"></script></body></html>");
        };

        filter.doFilter(request, response, chain);

        String html = response.getContentAsString();
        assertTrue(html.contains("accessToken"));
        assertTrue(html.indexOf("accessToken") < html.indexOf("scalar/scalar.js"));
    }

    @Test
    void otherPagesAreLeftAlone() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/v3/api-docs");
        MockHttpServletResponse response = new MockHttpServletResponse();
        FilterChain chain = (req, res) -> res.getWriter().write("{\"openapi\":\"3.0.1\"}");

        filter.doFilter(request, response, chain);

        assertFalse(response.getContentAsString().contains("accessToken"));
    }
}
