package com.project.bluemoon.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.project.bluemoon.identity.entity.AccountStatus;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import java.time.Instant;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtFilter;
    private final ObjectMapper objectMapper;

    public SecurityConfig(JwtAuthenticationFilter jwtFilter, ObjectMapper objectMapper) {
        this.jwtFilter = jwtFilter;
        this.objectMapper = objectMapper;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http.csrf(AbstractHttpConfigurer::disable)
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint(customAuthenticationEntryPoint())
                .accessDeniedHandler(customAccessDeniedHandler())
            )
            .authorizeHttpRequests(auth -> auth
                // Public authentication endpoints
                .requestMatchers("/api/v1/auth/login", "/api/v1/auth/register", "/api/v1/auth/refresh", "/api/v1/auth/logout").permitAll()

                // ADMIN only endpoints (requires ACTIVE status)
                .requestMatchers("/api/v1/admin/**").access(hasActiveRole("ADMIN"))
                .requestMatchers("/api/v1/verification-requests/pending").access(hasActiveRole("ADMIN"))
                .requestMatchers("/api/v1/verification-requests/*/approve").access(hasActiveRole("ADMIN"))
                .requestMatchers("/api/v1/verification-requests/*/reject").access(hasActiveRole("ADMIN"))

                // MANAGER, ADMIN, and ACCOUNTANT can read persons; only MANAGER and ADMIN can create/update
                .requestMatchers(HttpMethod.GET, "/api/v1/persons/**").access(hasActiveRole("MANAGER", "ADMIN", "ACCOUNTANT"))
                .requestMatchers("/api/v1/persons/**").access(hasActiveRole("MANAGER", "ADMIN"))

                // All other API endpoints require authentication
                .requestMatchers("/api/v1/**").authenticated()
                .anyRequest().permitAll()
            )
            .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public AuthenticationEntryPoint customAuthenticationEntryPoint() {
        return (request, response, authException) -> {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");

            ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                    HttpStatus.UNAUTHORIZED, "Yêu cầu cần xác thực hoặc token không hợp lệ");
            problem.setTitle("Unauthorized");
            problem.setProperty("code", "UNAUTHORIZED");
            problem.setProperty("errorCode", "UNAUTHORIZED");
            problem.setProperty("timestamp", Instant.now());

            objectMapper.writeValue(response.getWriter(), problem);
        };
    }

    @Bean
    public AccessDeniedHandler customAccessDeniedHandler() {
        return (request, response, accessDeniedException) -> {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.setCharacterEncoding("UTF-8");

            ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                    HttpStatus.FORBIDDEN, "Bạn không có quyền thực hiện thao tác này");
            problem.setTitle("Access Denied");
            problem.setProperty("code", "FORBIDDEN");
            problem.setProperty("errorCode", "FORBIDDEN");
            problem.setProperty("timestamp", Instant.now());

            objectMapper.writeValue(response.getWriter(), problem);
        };
    }

    private static AuthorizationManager<RequestAuthorizationContext> hasActiveRole(String... roles) {
        Set<String> roleSet = Arrays.stream(roles)
                .map(r -> r.startsWith("ROLE_") ? r : "ROLE_" + r)
                .collect(Collectors.toSet());
        return (authenticationSupplier, context) -> {
            Authentication auth = authenticationSupplier.get();
            if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
                return new AuthorizationDecision(false);
            }
            if (!(auth.getPrincipal() instanceof UserPrincipal principal)) {
                return new AuthorizationDecision(false);
            }
            if (principal.getStatus() != AccountStatus.ACTIVE) {
                return new AuthorizationDecision(false);
            }
            boolean hasRole = auth.getAuthorities().stream()
                    .anyMatch(a -> roleSet.contains(a.getAuthority()));
            return new AuthorizationDecision(hasRole);
        };
    }
}
