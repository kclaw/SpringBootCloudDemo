package com.example.apigateway.ratelimit;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Token-bucket settings for the gateway rate limiter.
 *
 * @param enabled          whether request rate limiting is active
 * @param replenishRate    sustained requests per second per key
 * @param burstCapacity    maximum bucket size (short bursts allowed)
 * @param requestedTokens  tokens consumed by each request
 */
@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("10") int replenishRate,
        @DefaultValue("20") int burstCapacity,
        @DefaultValue("1") int requestedTokens) {

    public RateLimitProperties {
        if (replenishRate <= 0) {
            throw new IllegalArgumentException("app.rate-limit.replenish-rate must be > 0");
        }
        if (burstCapacity <= 0) {
            throw new IllegalArgumentException("app.rate-limit.burst-capacity must be > 0");
        }
        if (requestedTokens <= 0) {
            throw new IllegalArgumentException("app.rate-limit.requested-tokens must be > 0");
        }
    }
}
