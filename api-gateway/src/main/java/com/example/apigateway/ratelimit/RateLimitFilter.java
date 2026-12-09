package com.example.apigateway.ratelimit;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter.Response;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Applies a Redis-backed token bucket to every routed API request and returns
 * {@code 429 Too Many Requests} with a JSON body when the bucket is empty.
 *
 * <p>The key is {@code <routeId>:<principal>} (or the client address for an
 * unauthenticated request), so the limit is per user and per route, and every
 * gateway replica shares the same counters in Redis.</p>
 *
 * <p>Only requests handled by a gateway route are limited. Actuator endpoints
 * such as {@code /actuator/health/liveness} are served by a different handler
 * mapping and are never throttled, so Kubernetes probes keep working.</p>
 */
@Component
@ConditionalOnProperty(prefix = "app.rate-limit", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RateLimitFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private final RedisRateLimiter rateLimiter;
    private final KeyResolver keyResolver;
    private final RateLimitProperties properties;
    private final ObjectMapper objectMapper;

    public RateLimitFilter(RedisRateLimiter rateLimiter,
                           KeyResolver keyResolver,
                           RateLimitProperties properties,
                           ObjectMapper objectMapper) {
        this.rateLimiter = rateLimiter;
        this.keyResolver = keyResolver;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
        if (route == null) {
            // Not a routed API request (e.g. an actuator endpoint): never throttle.
            return chain.filter(exchange);
        }
        String routeId = route.getId();

        return keyResolver.resolve(exchange)
                .switchIfEmpty(Mono.just(routeId + ":anonymous"))
                .flatMap(key -> rateLimiter.isAllowed(routeId, key)
                        .map(Optional::of)
                        // Fail open: if Redis is unavailable, keep the API usable
                        // (the outbox path is designed to survive a Redis outage)
                        // instead of turning the limiter into a single point of
                        // failure. The empty Optional means "allow".
                        .onErrorResume(error -> {
                            log.warn("Rate limiter unavailable for route {}; allowing request",
                                    routeId, error);
                            return Mono.just(Optional.empty());
                        }))
                .flatMap(result -> {
                    if (result.isEmpty()) {
                        return chain.filter(exchange);
                    }
                    Response response = result.get();
                    response.getHeaders().forEach((name, value) ->
                            exchange.getResponse().getHeaders().set(name, value));
                    if (response.isAllowed()) {
                        return chain.filter(exchange);
                    }
                    return error(exchange, HttpStatus.TOO_MANY_REQUESTS,
                            "Rate limit exceeded");
                });
    }

    private Mono<Void> error(ServerWebExchange exchange, HttpStatus status, String message) {
        ServerHttpResponse response = exchange.getResponse();
        String detail = message;
        if (status == HttpStatus.TOO_MANY_REQUESTS) {
            long retryAfterSeconds = Math.max(1L,
                    (long) Math.ceil(1.0 / properties.replenishRate()));
            response.getHeaders().set(HttpHeaders.RETRY_AFTER, Long.toString(retryAfterSeconds));
            detail = message + ". Retry after " + retryAfterSeconds + " second(s).";
        }

        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("timestamp", Instant.now().toString());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());
        body.put("message", detail);
        body.put("path", exchange.getRequest().getPath().value());

        byte[] payload;
        try {
            payload = objectMapper.writeValueAsBytes(body);
        } catch (JsonProcessingException e) {
            payload = ("{\"status\":" + status.value()
                    + ",\"error\":\"" + status.getReasonPhrase() + "\"}")
                    .getBytes(StandardCharsets.UTF_8);
        }
        return response.writeWith(Mono.just(response.bufferFactory().wrap(payload)));
    }

    /**
     * Run before the routing filters so a limited request never reaches a
     * backend service.
     */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 1000;
    }
}
