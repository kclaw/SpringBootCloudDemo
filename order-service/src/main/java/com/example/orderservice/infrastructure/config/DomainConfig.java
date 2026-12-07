package com.example.orderservice.infrastructure.config;

import com.example.orderservice.domain.model.PricingPolicy;
import com.example.orderservice.domain.port.ProductRepository;
import com.example.orderservice.domain.service.OrderPricingService;
import com.example.orderservice.domain.service.StockAllocationService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Wires pure domain services. They deliberately carry no Spring annotations.
 */
@Configuration
public class DomainConfig {

    @Bean
    public PricingPolicy pricingPolicy() {
        return PricingPolicy.standardUsd();
    }

    @Bean
    public OrderPricingService orderPricingService(PricingPolicy pricingPolicy) {
        return new OrderPricingService(pricingPolicy);
    }

    @Bean
    public StockAllocationService stockAllocationService(ProductRepository products) {
        return new StockAllocationService(products);
    }
}
