package com.example.apigateway.ratelimit;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RateLimiter.Response;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RateLimitFilterTest {

    private final RedisRateLimiter rateLimiter = mock(RedisRateLimiter.class);
    private final KeyResolver keyResolver = exchange -> Mono.just("api:alice");
    private final RateLimitProperties properties = new RateLimitProperties(true, 10, 20, 1);
    private final RateLimitFilter filter =
            new RateLimitFilter(rateLimiter, keyResolver, properties, new ObjectMapper());

    @Test
    void forwardsRequestWhenTokenIsAvailable() {
        when(rateLimiter.isAllowed("api", "api:alice"))
                .thenReturn(Mono.just(new Response(true, Map.of("X-RateLimit-Remaining", "9"))));

        MockServerWebExchange exchange = exchange("/api/catalog");
        AtomicBoolean forwarded = new AtomicBoolean();

        filter.filter(exchange, ex -> {
            forwarded.set(true);
            return Mono.empty();
        }).block();

        assertThat(forwarded).isTrue();
        assertThat(exchange.getResponse().getHeaders().getFirst("X-RateLimit-Remaining"))
                .isEqualTo("9");
    }

    @Test
    void returns429JsonWhenTokenBucketIsEmpty() {
        when(rateLimiter.isAllowed("api", "api:alice"))
                .thenReturn(Mono.just(new Response(false, Map.of("X-RateLimit-Remaining", "0"))));

        MockServerWebExchange exchange = exchange("/api/catalog");
        AtomicBoolean forwarded = new AtomicBoolean();

        filter.filter(exchange, ex -> {
            forwarded.set(true);
            return Mono.empty();
        }).block();

        assertThat(forwarded).isFalse();
        assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(exchange.getResponse().getHeaders().getFirst(HttpHeaders.RETRY_AFTER))
                .isEqualTo("1");
        assertThat(exchange.getResponse().getHeaders().getFirst("X-RateLimit-Remaining"))
                .isEqualTo("0");
        assertThat(exchange.getResponse().getHeaders().getContentType())
                .isEqualTo(org.springframework.http.MediaType.APPLICATION_JSON);
        assertThat(exchange.getResponse().getBodyAsString().block())
                .contains("\"status\":429")
                .contains("Rate limit exceeded");
    }

    @Test
    void failsOpenWhenRedisIsUnavailable() {
        when(rateLimiter.isAllowed("api", "api:alice"))
                .thenReturn(Mono.error(new IllegalStateException("redis down")));

        MockServerWebExchange exchange = exchange("/api/catalog");
        AtomicBoolean forwarded = new AtomicBoolean();

        filter.filter(exchange, ex -> {
            forwarded.set(true);
            return Mono.empty();
        }).block();

        // Limiting is best-effort: a Redis outage must not take the API down.
        assertThat(forwarded).isTrue();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
    }

    @Test
    void neverThrottlesActuatorEndpoints() {
        MockServerWebExchange exchange = exchange("/actuator/health/liveness");
        AtomicBoolean forwarded = new AtomicBoolean();

        filter.filter(exchange, ex -> {
            forwarded.set(true);
            return Mono.empty();
        }).block();

        assertThat(forwarded).isTrue();
        assertThat(exchange.getResponse().getStatusCode()).isNull();
    }

    private static MockServerWebExchange exchange(String path) {
        MockServerWebExchange exchange = MockServerWebExchange.from(
                MockServerHttpRequest.get(path).build());
        if (path.startsWith("/api/")) {
            Route route = mock(Route.class);
            when(route.getId()).thenReturn("api");
            exchange.getAttributes().put(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR, route);
        }
        return exchange;
    }
}
