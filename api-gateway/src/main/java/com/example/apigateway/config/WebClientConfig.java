package com.example.apigateway.config;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

/**
 * WebClients used by the gateway. The {@code @LoadBalanced} builder resolves
 * service IDs (e.g. {@code http://user-service}) through Eureka / Spring Cloud
 * LoadBalancer. The plain builder is for fixed in-cluster URLs such as Keycloak.
 */
@Configuration
public class WebClientConfig {

    @Bean
    @LoadBalanced
    WebClient.Builder loadBalancedWebClientBuilder() {
        return WebClient.builder();
    }

    @Bean
    WebClient.Builder plainWebClientBuilder() {
        return WebClient.builder();
    }

    @Bean
    WebClient userServiceClient(@Qualifier("loadBalancedWebClientBuilder") WebClient.Builder builder) {
        return builder.baseUrl("http://user-service").build();
    }
}
