package com.example.orderservice.infrastructure.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * OIDC + OAuth2 JWT resource server. Defense in depth: order-service validates
 * JWT independently even behind authenticated api-gateway.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class OrderServiceSecurityConfig {

    private final GatewayCustomerIdFilter gatewayCustomerIdFilter = new GatewayCustomerIdFilter();

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(csrf -> csrf.disable()) // stateless Bearer token; not a cookie app
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**", "/actuator/health/liveness", "/actuator/health/readiness").permitAll()
                        // scopes/object-level checks are applied on controllers with @PreAuthorize
                        .requestMatchers(HttpMethod.POST, "/orders").hasAuthority("SCOPE_orders.write")
                        .requestMatchers(HttpMethod.POST, "/orders/*/cancel").hasAuthority("SCOPE_orders.cancel")
                        .requestMatchers(HttpMethod.GET, "/orders/**").hasAuthority("SCOPE_orders.read")
                        .requestMatchers(HttpMethod.GET, "/catalog/**").hasAuthority("SCOPE_catalog.read")
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(Customizer.withDefaults()))
                // After JWT authentication: fold the gateway's JIT customer id
                // into the authenticated token's claims.
                .addFilterAfter(gatewayCustomerIdFilter, BearerTokenAuthenticationFilter.class)
                .build();
    }

    @Bean
    JwtAuthenticationConverter jwtAuthenticationConverter() {
        return SbcJwtAuthenticationConverter.create();
    }
}
