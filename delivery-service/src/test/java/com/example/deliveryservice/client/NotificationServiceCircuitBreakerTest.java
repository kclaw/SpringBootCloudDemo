package com.example.deliveryservice.client;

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

/** Confirms the notification feed call is wrapped by the configured aspects. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE, properties = {
        "eureka.client.enabled=false",
        "spring.cloud.discovery.enabled=false"
})
@Import(NotificationServiceCircuitBreakerTest.TestSecurity.class)
class NotificationServiceCircuitBreakerTest {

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
    private NotificationServiceClient client;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @Autowired
    private RetryRegistry retryRegistry;

    @Test
    void notificationClientIsProxiedAndConfigured() {
        assertThat(AopUtils.isAopProxy(client)).isTrue();

        CircuitBreaker breaker = circuitBreakerRegistry.circuitBreaker("notificationService");
        assertThat(breaker.getCircuitBreakerConfig().getFailureRateThreshold()).isEqualTo(60f);
        assertThat(breaker.getCircuitBreakerConfig().getMinimumNumberOfCalls()).isEqualTo(3);
        assertThat(breaker.getCircuitBreakerConfig().getWaitIntervalFunctionInOpenState()).isNotNull();
        assertThat(retryRegistry.retry("notificationService").getRetryConfig().getMaxAttempts()).isEqualTo(3);
    }

    @Test
    void openCircuitRejectsCallsWithoutTouchingTheUpstream() {
        CircuitBreaker breaker = CircuitBreaker.of("test-open-fast", CircuitBreakerConfig.custom()
                .slidingWindowSize(5)
                .minimumNumberOfCalls(3)
                .failureRateThreshold(60)
                .waitDurationInOpenState(Duration.ofSeconds(10))
                .build());
        Supplier<String> failing = () -> { throw new IllegalStateException("feed down"); };

        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> breaker.executeSupplier(failing))
                    .isInstanceOf(IllegalStateException.class);
        }
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        AtomicInteger upstreamCalls = new AtomicInteger();
        assertThatThrownBy(() -> breaker.executeSupplier(() -> {
            upstreamCalls.incrementAndGet();
            return "ok";
        })).isInstanceOf(CallNotPermittedException.class);
        assertThat(upstreamCalls).hasValue(0);
    }
}
