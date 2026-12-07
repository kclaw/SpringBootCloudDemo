package com.example.apigateway.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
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
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.ReactiveOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Gateway BFF filter. For every routed request it:
 *
 * <ol>
 *   <li>strips any client-supplied {@code X-Customer-Id} (never trusted),</li>
 *   <li>relays the session's access token as a Bearer token (browser login),
 *       or leaves the incoming Bearer token in place (API clients),</li>
 *   <li>uses the token's {@code customer_id} claim when present, otherwise
 *       asks user-service to map the token's {@code sub} to a stable numeric
 *       customer id (JIT provisioning, cached per subject),</li>
 *   <li>forwards the result as {@code X-Customer-Id} to the backend.</li>
 * </ol>
 *
 * <p>It replaces Spring Cloud Gateway's {@code TokenRelay} filter, which in
 * this version mutates the request through {@code ServerHttpRequest.mutate()}.
 * That delegates to the original (read-only) headers and throws
 * {@code UnsupportedOperationException} once the exchange has been decorated
 * here. Building the headers ourselves keeps the request fully mutable.</p>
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
    private final ObjectProvider<ReactiveOAuth2AuthorizedClientManager> clientManagerProvider;
    private final Map<String, Long> cache = new ConcurrentHashMap<>();

    public CustomerProvisioningFilter(@Qualifier("userServiceClient") WebClient userService,
                                      ObjectProvider<ReactiveOAuth2AuthorizedClientManager> clientManagerProvider) {
        this.userService = userService;
        this.clientManagerProvider = clientManagerProvider;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        return ReactiveSecurityContextHolder.getContext()
                .map(SecurityContext::getAuthentication)
                .flatMap(auth -> Mono.zip(
                        resolveCustomerId(auth).defaultIfEmpty(0L),
                        resolveAccessToken(auth).defaultIfEmpty("")))
                .map(tuple -> forward(exchange, tuple.getT1(), tuple.getT2()))
                .defaultIfEmpty(forward(exchange, 0L, ""))
                .flatMap(chain::filter);
    }

    private Mono<Long> resolveCustomerId(Authentication auth) {
        String sub = null;
        Object claim = null;
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            sub = jwtAuth.getToken().getSubject();
            claim = jwtAuth.getToken().getClaim("customer_id");
        } else if (auth.getPrincipal() instanceof OidcUser oidc) {
            sub = oidc.getSubject();
            claim = oidc.getClaims().get("customer_id");
        }

        Long fromClaim = asLong(claim);
        if (fromClaim != null) {
            return Mono.just(fromClaim);
        }
        if (sub == null || sub.isBlank()) {
            return Mono.empty();
        }
        return Mono.justOrEmpty(cache.get(sub)).switchIfEmpty(provision(sub));
    }

    /**
     * Bearer requests already carry their token; BFF sessions keep the token
     * in the authorized-client repository. The manager loads it and refreshes
     * it when necessary.
     */
    private Mono<String> resolveAccessToken(Authentication auth) {
        if (auth instanceof JwtAuthenticationToken jwtAuth) {
            return Mono.just(jwtAuth.getToken().getTokenValue());
        }
        if (auth instanceof OAuth2AuthenticationToken oauth) {
            ReactiveOAuth2AuthorizedClientManager manager = clientManagerProvider.getIfAvailable();
            if (manager == null) {
                return Mono.empty();
            }
            OAuth2AuthorizeRequest request = OAuth2AuthorizeRequest
                    .withClientRegistrationId(oauth.getAuthorizedClientRegistrationId())
                    .principal(auth)
                    .build();
            return manager.authorize(request)
                    .map(OAuth2AuthorizedClient::getAccessToken)
                    .map(OAuth2AccessToken::getTokenValue);
        }
        return Mono.empty();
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
