package com.example.apigateway.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpRequestDecorator;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * API gateway filter. For every routed Bearer request it:
 *
 * <ol>
 *   <li>strips any client-supplied {@code X-Customer-Id} (never trusted),</li>
 *   <li>keeps the incoming Bearer token in place,</li>
 *   <li>uses the token's {@code customer_id} claim when present, otherwise
 *       asks user-service to map the token's {@code sub} to a stable numeric
 *       customer id (JIT provisioning, cached per subject),</li>
 *   <li>forwards the result as {@code X-Customer-Id} to the backend.</li>
 * </ol>
 *
 * <p>The gateway is API-only: there is no browser session or authorized-client
 * repository here. The SPA logs in directly with Keycloak (PKCE) and sends the
 * Bearer token itself.</p>
 *
 * <p>Backends are ClusterIP-only and order-service only trusts this header
 * after the gateway has stripped any inbound value; see
 * {@code GatewayCustomerIdFilter} in order-service.</p>
 */
@Component
public class CustomerProvisioningFilter implements GlobalFilter, Ordered {

    public static final String CUSTOMER_HEADER = "X-Customer-Id";

    private static final Logger log = LoggerFactory.getLogger(CustomerProvisioningFilter.class);

    private final WebClient userService;
    private final Map<String, Long> cache = new ConcurrentHashMap<>();

    public CustomerProvisioningFilter(@Qualifier("userServiceClient") WebClient userService) {
        this.userService = userService;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .flatMap(auth -> resolveCustomerId(auth)
                        .defaultIfEmpty(0L)
                        .map(customerId -> forward(exchange, customerId, accessToken(auth))))
                .defaultIfEmpty(forward(exchange, 0L, ""))
                .flatMap(chain::filter);
    }

    private Mono<Long> resolveCustomerId(Authentication auth) {
        if (!(auth instanceof JwtAuthenticationToken jwtAuth)) {
            return Mono.empty();
        }
        String sub = jwtAuth.getToken().getSubject();
        Long fromClaim = asLong(jwtAuth.getToken().getClaim("customer_id"));
        if (fromClaim != null) {
            return Mono.just(fromClaim);
        }
        if (sub == null || sub.isBlank()) {
            return Mono.empty();
        }
        return Mono.justOrEmpty(cache.get(sub)).switchIfEmpty(provision(sub));
    }

    private static String accessToken(Authentication auth) {
        return auth instanceof JwtAuthenticationToken jwtAuth
                ? jwtAuth.getToken().getTokenValue()
                : "";
    }

    private Mono<Long> provision(String sub) {
        return userService.get()
                .uri("/internal/customers/by-sub/{sub}", sub)
                .retrieve()
                .bodyToMono(CustomerView.class)
                .map(CustomerView::customerId)
                .doOnNext(id -> cache.put(sub, id))
                .onErrorResume(e -> {
                    log.warn("JIT customer provisioning failed for sub {}: {}", sub, e.toString());
                    return Mono.empty();
                });
    }

    /**
     * Copy the headers into a mutable map: Spring 6.1 hands the request's
     * read-only header view to header mutators, so neither {@code remove} nor
     * {@code set} may be called on it directly.
     */
    private ServerWebExchange forward(ServerWebExchange exchange, long customerId, String accessToken) {
        HttpHeaders headers = new HttpHeaders();
        headers.putAll(exchange.getRequest().getHeaders());
        headers.remove(CUSTOMER_HEADER); // never trust the client
        if (customerId > 0) {
            headers.set(CUSTOMER_HEADER, Long.toString(customerId));
        }
        if (accessToken != null && !accessToken.isBlank()) {
            headers.setBearerAuth(accessToken);
        }

        ServerHttpRequest decorated = new ServerHttpRequestDecorator(exchange.getRequest()) {
            @Override
            public HttpHeaders getHeaders() {
                return headers;
            }
        };
        return exchange.mutate().request(decorated).build();
    }

    private static Long asLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String text && text.matches("[0-9]+")) {
            return Long.valueOf(text);
        }
        return null;
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE - 100;
    }

    /** Mirrors user-service's response. */
    public record CustomerView(String sub, long customerId) { }
}
