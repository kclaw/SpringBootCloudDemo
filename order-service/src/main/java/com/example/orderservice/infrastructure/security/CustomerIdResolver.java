package com.example.orderservice.infrastructure.security;

import com.example.orderservice.domain.model.CustomerId;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

/**
 * Resolves order-service CustomerId from the authenticated OIDC/OAuth2 JWT,
 * never from caller-supplied request JSON. `sub` must be numeric or a
 * `customer_id` / `customerId` claim must carry the order-service customer id.
 */
public final class CustomerIdResolver {

    private CustomerIdResolver() { }

    public static CustomerId resolve(Authentication authentication) {
        if (authentication instanceof JwtAuthenticationToken jwtAuthenticationToken) {
            return resolve(jwtAuthenticationToken.getToken());
        }
        throw new AccessDeniedException("JWT authentication is required");
    }

    public static CustomerId resolve(Jwt jwt) {
        String claim = firstClaim(jwt, "customer_id", "customerId");
        if (claim != null && !claim.isBlank()) {
            return new CustomerId(parseLong(claim, "customer_id"));
        }
        String subject = jwt.getSubject();
        if (subject != null && subject.matches("[0-9]+")) {
            return new CustomerId(parseLong(subject, "sub"));
        }
        throw new AccessDeniedException("JWT must contain numeric sub or customer_id claim");
    }

    private static String firstClaim(Jwt jwt, String... names) {
        for (String name : names) {
            Object value = jwt.getClaim(name);
            if (value instanceof String s) {
                return s;
            }
            if (value instanceof Number n) {
                return n.toString();
            }
        }
        return null;
    }

    private static long parseLong(String value, String name) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            throw new AccessDeniedException(name + " must be numeric for order-service");
        }
    }
}
