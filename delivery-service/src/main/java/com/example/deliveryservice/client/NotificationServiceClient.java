package com.example.deliveryservice.client;

import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.ResourceAccessException;

import java.util.Arrays;
import java.util.List;

/**
 * Thin HTTP client for the upstream notification-service.
 *
 * The base URL uses Eureka's virtual host name, so a @LoadBalanced RestClient
 * resolves a live instance. The caller's OAuth2 bearer token is forwarded,
 * which is what allows notification-service to enforce
 * {@code SCOPE_notifications.read} on GET /notifications.
 *
 * <p>The feed is behind a circuit breaker with a bounded retry: a failing
 * upstream is attempted up to three times, then the breaker opens and later
 * syncs fail fast with {@link NotificationFeedUnavailableException}, which the
 * web layer renders as 503 + Retry-After.</p>
 */
@Component
public class NotificationServiceClient {

    private static final Logger log = LoggerFactory.getLogger(NotificationServiceClient.class);

    private final RestClient restClient;

    public NotificationServiceClient(@Qualifier("loadBalancedRestClientBuilder") RestClient.Builder builder) {
        this.restClient = builder.baseUrl("http://notification-service").build();
    }

    @CircuitBreaker(name = "notificationService", fallbackMethod = "unavailableFallback")
    @Retry(name = "notificationService")
    public List<Notification> fetch(String authorization) {
        try {
            var request = restClient.get().uri("/notifications");
            if (authorization != null && !authorization.isBlank()) {
                request = request.header(HttpHeaders.AUTHORIZATION, authorization);
            }
            Notification[] body = request.retrieve().body(Notification[].class);
            return body == null ? List.of() : Arrays.asList(body);
        } catch (RestClientResponseException e) {
            throw new NotificationFeedUnavailableException(
                    "notification-service returned " + e.getStatusCode(), e);
        } catch (ResourceAccessException e) {
            throw new NotificationFeedUnavailableException("notification-service is unreachable", e);
        }
    }

    private List<Notification> unavailableFallback(String authorization, Throwable throwable) {
        log.warn("notification feed call failed: {}", throwable.toString());
        throw new NotificationFeedUnavailableException(
                "notification-service is unavailable (circuit breaker): " + throwable.getMessage(), throwable);
    }
}
