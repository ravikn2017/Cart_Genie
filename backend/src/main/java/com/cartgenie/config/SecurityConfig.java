package com.cartgenie.config;

import com.cartgenie.dto.ErrorResponse;
import com.cartgenie.security.AgentRecorderFilter;
import com.cartgenie.security.JwtAuthenticationFilter;
import com.cartgenie.service.CustomUserDetailsService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.expression.method.DefaultMethodSecurityExpressionHandler;
import org.springframework.security.access.expression.method.MethodSecurityExpressionHandler;
import org.springframework.security.access.hierarchicalroles.RoleHierarchy;
import org.springframework.security.access.hierarchicalroles.RoleHierarchyImpl;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final CustomUserDetailsService userDetailsService;
    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final AgentRecorderFilter agentRecorderFilter;
    private final ObjectMapper objectMapper;

    @Value("${app.cors.allowed-origins}")
    private String allowedOrigins;

    public SecurityConfig(
            CustomUserDetailsService userDetailsService,
            JwtAuthenticationFilter jwtAuthenticationFilter,
            AgentRecorderFilter agentRecorderFilter,
            ObjectMapper objectMapper
    ) {
        this.userDetailsService = userDetailsService;
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.agentRecorderFilter = agentRecorderFilter;
        this.objectMapper = objectMapper;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .httpBasic(AbstractHttpConfigurer::disable)
                .formLogin(AbstractHttpConfigurer::disable)
                .userDetailsService(userDetailsService)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) ->
                                writeError(request, response, HttpStatus.UNAUTHORIZED, "Authentication required"))
                        .accessDeniedHandler((request, response, accessDeniedException) ->
                                writeError(request, response, HttpStatus.FORBIDDEN, "Access denied"))
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                        .requestMatchers(
                                "/scalar",
                                "/scalar/**",
                                "/v3/api-docs",
                                "/v3/api-docs/**",
                                "/v3/api-docs.yaml"
                        ).permitAll()
                        .requestMatchers(
                                HttpMethod.POST,
                                "/api/v1/auth/register",
                                "/api/v1/auth/login",
                                "/api/v1/auth/refresh"
                        ).permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/inventory").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/inventory/*/product-reviews").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/v1/refund-terms").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/v1/inventory").hasAnyRole("STORE_MANAGER", "ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/inventory/**").hasAnyRole("STORE_MANAGER", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/orders/*/refund-requests").hasAnyRole("STORE_MANAGER", "ADMIN", "AGENT")
                        .requestMatchers(HttpMethod.GET, "/api/v1/refund-requests").hasAnyRole("STORE_MANAGER", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/refund-requests/*/approve").hasAnyRole("STORE_MANAGER", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/refund-requests/*/reject").hasAnyRole("STORE_MANAGER", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/refund-policy").hasAnyRole("STORE_MANAGER", "ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/refund-policy").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/agent/refund-policy").hasRole("AGENT")
                        .requestMatchers(HttpMethod.GET, "/api/v1/accounts").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/audit-logs").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/agent-turns").hasAuthority("AGENT_RECORDER")
                        .requestMatchers(HttpMethod.GET, "/api/v1/agent-turns").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/agent-turns/*").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/v1/users").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/v1/users/*/role").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/v1/product-reviews/*/likes").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/product-reviews/*/likes").hasRole("CUSTOMER")
                        .requestMatchers(HttpMethod.DELETE, "/api/v1/product-reviews/*").hasRole("ADMIN")
                        .requestMatchers(
                                "/api/v1/auth/logout",
                                "/api/v1/auth/me",
                                "/api/v1/accounts/me",
                                "/api/v1/accounts/me/**",
                                "/api/v1/cart",
                                "/api/v1/cart/**",
                                "/api/v1/orders",
                                "/api/v1/orders/**",
                                "/api/v1/product-reviews"
                        ).hasRole("CUSTOMER")
                        .anyRequest().authenticated()
                )
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .addFilterBefore(agentRecorderFilter, JwtAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    static RoleHierarchy roleHierarchy() {
        RoleHierarchyImpl hierarchy = new RoleHierarchyImpl();
        hierarchy.setHierarchy("ROLE_ADMIN > ROLE_STORE_MANAGER\nROLE_STORE_MANAGER > ROLE_CUSTOMER");
        return hierarchy;
    }

    @Bean
    static MethodSecurityExpressionHandler methodSecurityExpressionHandler(RoleHierarchy roleHierarchy) {
        DefaultMethodSecurityExpressionHandler handler = new DefaultMethodSecurityExpressionHandler();
        handler.setRoleHierarchy(roleHierarchy);
        return handler;
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(Arrays.asList(allowedOrigins.split(",")));
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(Arrays.asList("*"));
        configuration.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    private void writeError(
            HttpServletRequest request,
            HttpServletResponse response,
            HttpStatus status,
            String message
    ) throws IOException {
        response.setStatus(status.value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), ErrorResponse.of(status, message, request.getRequestURI()));
    }
}
