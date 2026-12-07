package com.example.orderservice.infrastructure.acl;

import com.example.orderservice.domain.exception.CustomerDirectoryUnavailableException;
import com.example.orderservice.domain.exception.CustomerNotFoundException;
import com.example.orderservice.domain.model.CustomerId;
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
 */
@Component
public class UserServiceClient {

    private final RestClient restClient;

    public UserServiceClient(@Qualifier("loadBalancedRestClientBuilder") RestClient.Builder builder) {
        this.restClient = builder.baseUrl("http://user-service").build();
    }

    public LegacyUserResponse fetch(long userId) {
        return fetch(userId, currentAuthorizationHeader());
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
