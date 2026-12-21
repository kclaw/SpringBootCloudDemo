package com.example.orderservice.infrastructure.acl;

import com.example.orderservice.domain.exception.CustomerDirectoryUnavailableException;
import com.example.orderservice.domain.exception.CustomerNotFoundException;
import com.example.orderservice.domain.model.CustomerId;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Thin HTTP client for remote user-service. Forwards the incoming OAuth2
 * `Authorization` bearer token so protected `/legacy/users` can require
 * `customer.read`. (Production may instead use OAuth2 client-credentials for
 * order-service + mTLS; see docs/OIDC_JWT.md.)
 *
 * <p>The call is guarded by a Resilience4j circuit breaker with a bounded
 * retry. A 404 means "no such customer" and is deliberately ignored by both,
 * while 5xx/timeouts count as failures. Once the breaker opens, calls fail
 * fast with {@link CustomerDirectoryUnavailableException} (mapped to 503)
 * instead of hammering user-service.</p>
 */
@Component
public class UserServiceClient {

    private static final Logger log = LoggerFactory.getLogger(UserServiceClient.class);

    private final RestClient restClient;

    public UserServiceClient(@Qualifier("loadBalancedRestClientBuilder") RestClient.Builder builder) {
        this.restClient = builder.baseUrl("http://user-service").build();
    }

    @CircuitBreaker(name = "userService", fallbackMethod = "unavailableFallback")
    @Retry(name = "userService")
    public LegacyUserResponse fetch(long userId) {
        return fetch(userId, currentAuthorizationHeader());
    }

    /**
     * Fallback for the annotated {@link #fetch(long)} call. Ignored 404s never
     * reach here, but keep the check so the business outcome is never changed
     * by resilience wiring.
     */
    private LegacyUserResponse unavailableFallback(long userId, Throwable throwable) {
        if (throwable instanceof CustomerNotFoundException notFound) {
            throw notFound;
        }
        log.warn("user-service ACL call failed for customer {}: {}", userId, throwable.toString());
        throw new CustomerDirectoryUnavailableException(
                "user-service is unavailable (circuit breaker): " + throwable.getMessage(), throwable);
    }

    public LegacyUserResponse fetch(long userId, String authorization) {
        try {
            var request = restClient.get()
                    .uri("/legacy/users/{id}", userId);
            if (authorization != null && !authorization.isBlank()) {
                request = request.header(HttpHeaders.AUTHORIZATION, authorization);
            }
            LegacyUserResponse body = request
                    .retrieve()
                    .body(LegacyUserResponse.class);
            if (body == null) {
                throw new CustomerNotFoundException(new CustomerId(userId));
            }
            return body;
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                throw new CustomerNotFoundException(new CustomerId(userId));
            }
            throw new CustomerDirectoryUnavailableException(
                    "user-service returned " + e.getStatusCode(), e);
        } catch (ResourceAccessException e) {
            throw new CustomerDirectoryUnavailableException("user-service is unreachable", e);
        }
    }

    private static String currentAuthorizationHeader() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servlet) {
            String authorization = servlet.getRequest().getHeader(HttpHeaders.AUTHORIZATION);
            return authorization != null ? authorization : "";
        }
        return "";
    }
}
