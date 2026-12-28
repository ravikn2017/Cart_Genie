package com.cartgenie.security;

import com.cartgenie.entity.Role;
import com.cartgenie.service.CustomUserDetailsService;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Signs the caller in from the {@code Authorization: Bearer} header.
 *
 * <p>This filter never rejects a request. With a missing or bad token the request stays anonymous,
 * and the route rules decide whether that is allowed.
 */
@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;
    private final CustomUserDetailsService userDetailsService;

    public JwtAuthenticationFilter(JwtService jwtService, CustomUserDetailsService userDetailsService) {
        this.jwtService = jwtService;
        this.userDetailsService = userDetailsService;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        String authHeader = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = authHeader.substring(7).trim();
        if (token.isEmpty()) {
            filterChain.doFilter(request, response);
            return;
        }

        try {
            String email = jwtService.extractEmail(token);
            // Keep a sign-in made by an earlier filter, such as the agent recorder key.
            if (email != null && SecurityContextHolder.getContext().getAuthentication() == null) {
                UserDetails userDetails = userDetailsService.loadUserByUsername(email);
                if (jwtService.isTokenValid(token, userDetails.getUsername())
                        && jwtService.isAgentTokenAllowed(token, ((CartGenieUserDetails) userDetails).getId())) {
                    CartGenieUserDetails principal = principalWithTokenRole(token, (CartGenieUserDetails) userDetails);
                    UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                            principal,
                            null,
                            principal.getAuthorities()
                    );
                    authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                    SecurityContextHolder.getContext().setAuthentication(authentication);
                }
            }
        } catch (JwtException | IllegalArgumentException | UsernameNotFoundException ex) {
            // Leave the request unauthenticated. Protected routes return 401.
        }

        filterChain.doFilter(request, response);
    }

    /**
     * Uses the role on the token instead of the stored one, so a role change applies on the next
     * login or refresh. This also lets a customer's AGENT token act as AGENT.
     */
    private CartGenieUserDetails principalWithTokenRole(String token, CartGenieUserDetails loaded) {
        Role role = jwtService.extractRole(token);
        if (role == null) {
            role = loaded.getRole();
        }
        return new CartGenieUserDetails(
                loaded.getId(),
                loaded.getUsername(),
                loaded.getPassword(),
                loaded.getName(),
                role
        );
    }
}
