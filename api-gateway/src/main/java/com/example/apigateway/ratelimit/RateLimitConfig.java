package com.example.apigateway.ratelimit;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.cloud.gateway.filter.ratelimit.KeyResolver;
import org.springframework.cloud.gateway.filter.ratelimit.RedisRateLimiter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.ReactiveSecurityContextHolder;
import org.springframework.security.core.context.SecurityContext;
import reactor.core.publisher.Mono;

import java.net.InetSocketAddress;

@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
@ConditionalOnProperty(prefix = "app.rate-limit", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RateLimitConfig {

    /**
     * Redis token bucket shared by every gateway replica. Keys are
     * {@code <routeId>:<principal>} (or the client address when there is no
     * authenticated principal), so one user cannot exhaust another user's
     * quota and a hot route does not consume the quota of the others.
     */
    @Bean
    public KeyResolver rateLimitKeyResolver() {
        return exchange -> {
            Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
            String routeId = route != null ? route.getId() : "api";
            String address = clientAddress(exchange.getRequest().getRemoteAddress());

            return ReactiveSecurityContextHolder.getContext()
                    .map(SecurityContext::getAuthentication)
                    .filter(Authentication::isAuthenticated)
                    .map(Authentication::getName)
                    .defaultIfEmpty("anonymous@" + address)
                    .map(identity -> routeId + ":" + identity);
        };
    }

    @Bean
    public RedisRateLimiter redisRateLimiter(RateLimitProperties properties) {
        // The Redis template and Lua script are supplied by Spring Cloud
        // Gateway's Redis auto-configuration via ApplicationContextAware.
        return new RedisRateLimiter(
                properties.replenishRate(),
                properties.burstCapacity(),
                properties.requestedTokens());
    }

    private static String clientAddress(InetSocketAddress remoteAddress) {
        if (remoteAddress == null) {
            return "unknown";
        }
        return remoteAddress.getAddress() != null
                ? remoteAddress.getAddress().getHostAddress()
                : remoteAddress.getHostString();
    }
}
