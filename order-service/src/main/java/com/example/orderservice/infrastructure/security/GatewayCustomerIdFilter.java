package com.example.orderservice.infrastructure.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Bridges a gateway-provisioned {@code X-Customer-Id} into the JWT-derived
 * identity used by {@link CustomerIdResolver} and {@code @orderSecurity}.
 *
 * <p>Self-registered users have no {@code customer_id} claim. The BFF gateway
 * resolves one (JIT) and sends it as an internal header. This filter copies it
 * into the authenticated JWT's claims, so all existing authorization logic
 * keeps reading the identity from {@code Authentication}/{@code Jwt} — never
 * from a request body. The gateway strips any client-supplied header, and this
 * service is ClusterIP-only behind that gateway.</p>
 *
 * <p>Runs only after bearer authentication has populated the security context.</p>
 */
public class GatewayCustomerIdFilter extends OncePerRequestFilter {

    public static final String CUSTOMER_HEADER = "X-Customer-Id";

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String raw = request.getHeader(CUSTOMER_HEADER);
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();

        if (raw != null && raw.matches("[0-9]+") && authentication instanceof JwtAuthenticationToken jwtAuth) {
            long customerId = Long.parseLong(raw);
            Jwt jwt = jwtAuth.getToken();
            Map<String, Object> claims = new HashMap<>(jwt.getClaims());
            claims.put("customer_id", customerId);

            Jwt enriched = new Jwt(jwt.getTokenValue(), jwt.getIssuedAt(), jwt.getExpiresAt(),
                    jwt.getHeaders(), claims);
            JwtAuthenticationToken enrichedAuth =
                    new JwtAuthenticationToken(enriched, jwtAuth.getAuthorities(), jwtAuth.getName());

            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(enrichedAuth);
            SecurityContextHolder.setContext(context);
        }

        filterChain.doFilter(request, response);
    }
}
