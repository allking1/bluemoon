package com.project.bluemoon.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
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

import java.time.Clock;
import java.time.Instant;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtFilter;
    private final ObjectMapper objectMapper;
    private final Clock clock;
    private final boolean swaggerUiEnabled;
    private final boolean apiDocsEnabled;

    public SecurityConfig(JwtAuthenticationFilter jwtFilter, ObjectMapper objectMapper) {
        this(jwtFilter, objectMapper, Clock.systemUTC(), false, false);
    }

    public SecurityConfig(JwtAuthenticationFilter jwtFilter, ObjectMapper objectMapper, Clock clock) {
        this(jwtFilter, objectMapper, clock, false, false);
    }

    @Autowired
    public SecurityConfig(
            JwtAuthenticationFilter jwtFilter,
            ObjectMapper objectMapper,
            Clock clock,
            @Value("${springdoc.swagger-ui.enabled:false}") boolean swaggerUiEnabled,
            @Value("${springdoc.api-docs.enabled:false}") boolean apiDocsEnabled) {
        this.jwtFilter = jwtFilter;
        this.objectMapper = objectMapper;
        this.clock = clock != null ? clock : Clock.systemUTC();
        this.swaggerUiEnabled = swaggerUiEnabled;
        this.apiDocsEnabled = apiDocsEnabled;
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
            .authorizeHttpRequests(auth -> {
                // Public authentication endpoints
                auth.requestMatchers("/api/v1/auth/login", "/api/v1/auth/register", "/api/v1/auth/refresh", "/api/v1/auth/logout").permitAll();
                // Spring error dispatch
                auth.requestMatchers("/error").permitAll();
                // OpenAPI / Swagger UI only when explicitly enabled via springdoc properties
                if (swaggerUiEnabled) {
                    auth.requestMatchers("/swagger-ui.html", "/swagger-ui/**").permitAll();
                }
                if (apiDocsEnabled) {
                    auth.requestMatchers("/v3/api-docs/**").permitAll();
                }
                // All API and other endpoints require authentication; role & ACTIVE checks live in services via CurrentAccount
                auth.requestMatchers("/api/v1/**").authenticated();
                auth.anyRequest().authenticated();
            })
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
            problem.setProperty("timestamp", Instant.now(clock));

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
            problem.setProperty("timestamp", Instant.now(clock));

            objectMapper.writeValue(response.getWriter(), problem);
        };
    }
}
