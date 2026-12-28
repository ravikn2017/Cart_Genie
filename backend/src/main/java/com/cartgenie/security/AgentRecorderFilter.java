package com.cartgenie.security;

import com.cartgenie.dto.ErrorResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Checks the recorder key on {@code POST /api/v1/agent-turns}, the only route it can open.
 *
 * <p>A valid key grants {@link #AUTHORITY} and nothing else. A wrong key gets 401 here. A request
 * with no key continues and is refused by the route rules.
 */
@Component
public class AgentRecorderFilter extends OncePerRequestFilter {

    /** Request header that carries the recorder key. */
    public static final String HEADER = "X-Agent-Recorder-Key";
    /** Authority granted to a request with a valid key. */
    public static final String AUTHORITY = "AGENT_RECORDER";
    static final String RECORD_PATH = "/api/v1/agent-turns";

    private final String recorderKey;
    private final ObjectMapper objectMapper;

    public AgentRecorderFilter(
            @Value("${app.agent-recorder.key:}") String recorderKey,
            ObjectMapper objectMapper
    ) {
        this.recorderKey = recorderKey == null ? "" : recorderKey.trim();
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod()) || !RECORD_PATH.equals(path(request));
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String provided = request.getHeader(HEADER);
        if (provided != null && !provided.isBlank()) {
            // With no key configured, every provided key is refused. A blank setting must not open
            // the route.
            if (recorderKey.isEmpty() || !keysMatch(provided.trim(), recorderKey)) {
                writeUnauthorized(request, response);
                return;
            }
            UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                    "agent-recorder",
                    null,
                    List.of(new SimpleGrantedAuthority(AUTHORITY))
            );
            SecurityContextHolder.getContext().setAuthentication(authentication);
        }
        filterChain.doFilter(request, response);
    }

    /**
     * Compares two keys without stopping at the first different byte, so response time does not
     * reveal how much of a guess was right.
     *
     * @param provided key from the request
     * @param expected configured key
     * @return true when the keys are identical
     */
    static boolean keysMatch(String provided, String expected) {
        byte[] providedBytes = provided.getBytes(StandardCharsets.UTF_8);
        byte[] expectedBytes = expected.getBytes(StandardCharsets.UTF_8);
        if (providedBytes.length != expectedBytes.length) {
            // Do a comparison anyway, so a wrong length takes about as long as a wrong key.
            MessageDigest.isEqual(expectedBytes, expectedBytes);
            return false;
        }
        return MessageDigest.isEqual(providedBytes, expectedBytes);
    }

    private static String path(HttpServletRequest request) {
        // The servlet path can be empty, depending on how the servlet is mapped, so fall back to
        // the URI.
        String servletPath = request.getServletPath();
        if (servletPath != null && !servletPath.isEmpty()) {
            return servletPath;
        }
        return request.getRequestURI();
    }

    private void writeUnauthorized(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setStatus(HttpStatus.UNAUTHORIZED.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(
                response.getOutputStream(),
                ErrorResponse.of(HttpStatus.UNAUTHORIZED, "Authentication required", request.getRequestURI())
        );
    }
}
