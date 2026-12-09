package com.example.apigateway.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;
import org.springframework.security.web.server.ServerAuthenticationEntryPoint;

/**
 * Spring Cloud Gateway as an API-only OAuth2 Resource Server.
 *
 * <p>The gateway no longer serves web pages or runs a browser login flow. The
 * React SPA is a separate static deployment ({@code frontend/}); it obtains a
 * token from Keycloak with Authorization Code + PKCE (public client) and calls
 * {@code /api/**} with {@code Authorization: Bearer ...}.</p>
 *
 * <p>The gateway validates JWTs (issuer/audience/JWKS) and enforces
 * authentication on API calls. Scope/object-level checks are enforced by
 * downstream services; the gateway also JIT-provisions a numeric customer id
 * for self-registered users.</p>
 */
@Configuration
public class GatewaySecurityConfig {

    @Bean
    SecurityWebFilterChain springSecurityFilterChain(ServerHttpSecurity http) {
        return http
                // Bearer-token API only: no browser session cookie auth.
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(exchange -> exchange
                        .pathMatchers("/actuator/health/**", "/actuator/health/liveness", "/actuator/health/readiness").permitAll()
                        // scopes / object-level checks are still enforced downstream
                        .anyExchange().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                .exceptionHandling(ex -> ex.authenticationEntryPoint(unauthorized()))
                .build();
    }

    /** 401 for missing/invalid bearer tokens; the SPA handles login itself. */
    private ServerAuthenticationEntryPoint unauthorized() {
        return (exchange, ex) -> {
            exchange.getResponse().setStatusCode(HttpStatus.UNAUTHORIZED);
            return exchange.getResponse().setComplete();
        };
    }
}
