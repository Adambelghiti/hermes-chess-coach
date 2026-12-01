package com.hermeschesscoach.security;

import com.hermeschesscoach.controller.ReviewBodyLimitFilter;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.config.annotation.web.configuration.WebSecurityCustomizer;
import org.springframework.web.cors.*;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.util.Arrays;
import java.util.List;

@Configuration(proxyBeanMethods = false)
public class ApiSecurityConfiguration {
    @Bean ConfiguredTokens configuredTokens(
            @Value("${hermes.auth.tokens:}") String tokens,
            @Value("${hermes.auth.dev-token:false}") boolean devToken,
            Environment environment) {
        return new ConfiguredTokens(DevCredentials.resolve(
                tokens, devToken, environment.acceptsProfiles(Profiles.of("production"))));
    }
    @Bean ApiRateLimiter apiRateLimiter(ConfiguredTokens tokens,
            @Value("${hermes.rate.requests-per-minute:240}") int requests,
            @Value("${hermes.rate.reviews-per-minute:12}") int reviews) {
        return new ApiRateLimiter(tokens.identities(), requests, reviews);
    }

    @Bean SecurityFilterChain apiSecurity(HttpSecurity http, ConfiguredTokens tokens, ApiRateLimiter limits,
            @Value("${hermes.cors.origins:}") String origins) throws Exception {
        CorsConfiguration cors = new CorsConfiguration();
        var allowed = origins.isBlank() ? List.<String>of() : Arrays.stream(origins.split(",")).map(String::trim).toList();
        for (String origin : allowed) {
            URI uri = URI.create(origin);
            if (!List.of("http", "https").contains(uri.getScheme()) || uri.getHost() == null
                    || uri.getRawUserInfo() != null || uri.getRawQuery() != null || uri.getRawFragment() != null
                    || !(uri.getPath().isEmpty()) || origin.contains("*")) throw new IllegalArgumentException("Invalid frontend origin");
        }
        cors.setAllowedOrigins(allowed);
        cors.setAllowedMethods(List.of("GET", "POST", "DELETE", "OPTIONS"));
        cors.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        cors.setExposedHeaders(List.of("Location", "Retry-After"));
        cors.setAllowCredentials(false); cors.setMaxAge(600L);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", cors);
        http.cors(c -> c.configurationSource(source))
                // Header-only bearer auth: no login, cookies, Basic auth, saved requests or sessions.
                .csrf(c -> c.disable()).requestCache(c -> c.disable())
                .logout(c -> c.disable()).httpBasic(c -> c.disable()).formLogin(c -> c.disable())
                .sessionManagement(c -> c.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(c -> c.dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
                        .requestMatchers("/actuator/health/liveness", "/actuator/health/readiness").permitAll()
                        .requestMatchers("/actuator/**").hasRole("OPS")
                        .requestMatchers("/api/**").hasRole("USER").anyRequest().denyAll())
                .exceptionHandling(c -> c.authenticationEntryPoint((r, s, e) -> reject(s, 401, "UNAUTHORIZED", "Authentication required"))
                        .accessDeniedHandler((r, s, e) -> reject(s, 403, "FORBIDDEN", "Access denied")))
                .oauth2ResourceServer(c -> c.opaqueToken(o -> o.introspector(tokens))
                        .authenticationEntryPoint((r, s, e) -> reject(s, 401, "UNAUTHORIZED", "Authentication required")))
                .addFilterBefore(new OncePerRequestFilter() {
                    @Override protected void doFilterInternal(HttpServletRequest r, HttpServletResponse s, FilterChain chain)
                            throws ServletException, IOException {
                        r.setAttribute(ReviewBodyLimitFilter.STARTED_NANOS, System.nanoTime());
                        chain.doFilter(r, s);
                    }
                }, BearerTokenAuthenticationFilter.class)
                .addFilterAfter(new OncePerRequestFilter() {
                    @Override protected void doFilterInternal(HttpServletRequest r, HttpServletResponse s, FilterChain chain)
                            throws ServletException, IOException {
                        var auth = SecurityContextHolder.getContext().getAuthentication();
                        if (auth != null && auth.isAuthenticated()) {
                            long retry = limits.admit(auth.getName(), ReviewBodyLimitFilter.isReviewSubmission(r));
                            if (retry > 0) {
                                s.setHeader("Retry-After", Long.toString(retry));
                                reject(s, 429, "RATE_LIMITED", "Caller request quota exceeded"); return;
                            }
                        }
                        chain.doFilter(r, s);
                    }
                }, BearerTokenAuthenticationFilter.class);
        return http.build();
    }

    @Bean WebSecurityCustomizer rejectedPaths() {
        return web -> web.requestRejectedHandler((r, s, e) -> reject(s, 400, "INVALID_REQUEST", "Invalid request"));
    }

    private static void reject(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status); response.setContentType("application/json");
        response.setHeader("Cache-Control", "no-store");
        if (status == 401) response.setHeader("WWW-Authenticate", "Bearer");
        response.getWriter().write("{\"status\":" + status + ",\"code\":\"" + code + "\",\"message\":\"" + message + "\"}");
    }
}
