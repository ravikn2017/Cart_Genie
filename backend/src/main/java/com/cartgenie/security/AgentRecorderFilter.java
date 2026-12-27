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

@Component
public class AgentRecorderFilter extends OncePerRequestFilter {

    public static final String HEADER = "X-Agent-Recorder-Key";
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

    static boolean keysMatch(String provided, String expected) {
        byte[] providedBytes = provided.getBytes(StandardCharsets.UTF_8);
        byte[] expectedBytes = expected.getBytes(StandardCharsets.UTF_8);
        if (providedBytes.length != expectedBytes.length) {
            MessageDigest.isEqual(expectedBytes, expectedBytes);
            return false;
        }
        return MessageDigest.isEqual(providedBytes, expectedBytes);
    }

    private static String path(HttpServletRequest request) {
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
