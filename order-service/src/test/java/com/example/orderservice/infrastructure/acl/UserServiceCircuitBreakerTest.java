package com.example.orderservice.infrastructure.acl;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.retry.RetryRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Confirms the ACL call is really wrapped by the configured Resilience4j aspects. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "spring.datasource.url=jdbc:h2:mem:acl-circuit-test;DB_CLOSE_DELAY=-1",
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false"
})
@Import(UserServiceCircuitBreakerTest.TestSecurity.class)
class UserServiceCircuitBreakerTest {

    /** webEnvironment=NONE skips web auto-config, so supply the decoder manually. */
    @TestConfiguration
    static class TestSecurity {
        @Bean
        JwtDecoder jwtDecoder() {
            return token -> Jwt.withTokenValue(token)
                    .header("alg", "none")
                    .claim("sub", "test")
                    .build();
        }
    }

    @Autowired
    private UserServiceClient client;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @Autowired
    private RetryRegistry retryRegistry;

    @Test
    void aclClientIsProxiedAndConfigured() {
        assertThat(AopUtils.isAopProxy(client)).isTrue();

        CircuitBreaker breaker = circuitBreakerRegistry.circuitBreaker("userService");
        assertThat(breaker.getCircuitBreakerConfig().getFailureRateThreshold()).isEqualTo(60f);
        assertThat(breaker.getCircuitBreakerConfig().getMinimumNumberOfCalls()).isEqualTo(3);
        assertThat(breaker.getCircuitBreakerConfig().getWaitIntervalFunctionInOpenState()).isNotNull();
        assertThat(breaker.getCircuitBreakerConfig().getPermittedNumberOfCallsInHalfOpenState()).isEqualTo(2);
        assertThat(retryRegistry.retry("userService").getRetryConfig().getMaxAttempts()).isEqualTo(3);
    }

    @Test
    void openCircuitRejectsCallsWithoutTouchingTheDownstream() {
        CircuitBreakerConfig config = CircuitBreakerConfig.custom()
                .slidingWindowSize(5)
                .minimumNumberOfCalls(3)
                .failureRateThreshold(60)
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .build();
        CircuitBreaker breaker = CircuitBreaker.of("test-open-fast", config);
        Supplier<String> failing = () -> { throw new IllegalStateException("downstream down"); };

        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> breaker.executeSupplier(failing))
                    .isInstanceOf(IllegalStateException.class);
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        AtomicInteger downstreamCalls = new AtomicInteger();
        assertThatThrownBy(() -> breaker.executeSupplier(() -> {
            downstreamCalls.incrementAndGet();
            return "ok";
        })).isInstanceOf(CallNotPermittedException.class);
        assertThat(downstreamCalls).hasValue(0);
    }
}
