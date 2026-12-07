package com.example.apigateway.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;

/**
 * Spring Cloud Gateway as an OAuth2 Resource Server for a React SPA.
 *
 * <ul>
 *   <li>Browser SPA: authenticates with Keycloak using Authorization Code + PKCE
 *       (public client). The browser holds the access token and calls
 *       {@code /api/**} with {@code Authorization: Bearer ...}.</li>
 *   <li>API clients: same Bearer token path.</li>
 * </ul>
 *
 * The gateway validates JWTs (issuer/audience/JWKS) and enforces authentication.
 * Scope/object-level checks are enforced by downstream services; the gateway also
 * JIT-provisions a numeric customer id for self-registered users.
 */
@Configuration
public class GatewaySecurityConfig {

    @Bean
    SecurityWebFilterChain springSecurityFilterChain(ServerHttpSecurity http) {
        return http
                // SPA sends Bearer tokens; no browser session cookie auth.
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(exchange -> exchange
                        .pathMatchers("/actuator/health/**", "/actuator/health/liveness", "/actuator/health/readiness").permitAll()
                        .pathMatchers("/", "/index.html", "/favicon.ico", "/error", "/assets/**").permitAll()
                        // scopes / object-level checks are still enforced downstream
                        .anyExchange().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .exceptionHandling(ex -> ex.authenticationEntryPoint(unauthorized()))
                .build();
    }

    /**
     * 401 for missing/invalid bearer token. The SPA handles login via Keycloak redirect.
     */
    private ServerAuthenticationEntryPoint unauthorized() {
        return (exchange, ex) -> {
            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            return exchange.getResponse().setComplete();
        };
    }
}