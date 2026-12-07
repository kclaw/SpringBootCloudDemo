package com.example.orderservice.domain.model;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Objects;

/**
 * Pricing rules used by the {@code OrderPricingService} domain service.
 * Expressed in the ubiquitous language, not as Spring configuration.
 */
public record PricingPolicy(
        Map<MembershipLevel, BigDecimal> membershipDiscountRates,
        int bulkQuantityThreshold,
        BigDecimal bulkDiscountRate,
        Money freeShippingThreshold,
        Money shippingFee,
        BigDecimal taxRate) {

    public PricingPolicy {
        Objects.requireNonNull(membershipDiscountRates, "membershipDiscountRates");
        membershipDiscountRates = Map.copyOf(membershipDiscountRates);
        if (bulkQuantityThreshold <= 0) {
            throw new IllegalArgumentException("bulkQuantityThreshold must be positive");
        }
        requireRate(bulkDiscountRate, "bulkDiscountRate");
        Objects.requireNonNull(freeShippingThreshold, "freeShippingThreshold");
        Objects.requireNonNull(shippingFee, "shippingFee");
        requireRate(taxRate, "taxRate");
        if (!freeShippingThreshold.currency().equals(shippingFee.currency())) {
            throw new IllegalArgumentException("shipping currency mismatch");
        }
    }

    public BigDecimal membershipRateFor(MembershipLevel level) {
        return membershipDiscountRates.getOrDefault(level, BigDecimal.ZERO);
    }

    /**
     * Demo rules: PLUS 5% / PREMIUM 10%, extra 3% from 10 units,
     * free shipping from 100 USD, 8% tax.
     */
    public static PricingPolicy standardUsd() {
        return new PricingPolicy(
                Map.of(
                        MembershipLevel.BASIC, BigDecimal.ZERO,
                        MembershipLevel.PLUS, new BigDecimal("0.05"),
                        MembershipLevel.PREMIUM, new BigDecimal("0.10")),
                10,
                new BigDecimal("0.03"),
                new Money(new BigDecimal("100.00"), "USD"),
                new Money(new BigDecimal("9.99"), "USD"),
                new BigDecimal("0.08"));
    }

    private static void requireRate(BigDecimal rate, String name) {
        Objects.requireNonNull(rate, name);
        if (rate.signum() < 0 || rate.compareTo(BigDecimal.ONE) > 0) {
            throw new IllegalArgumentException(name + " must be between 0 and 1");
        }
    }
}
