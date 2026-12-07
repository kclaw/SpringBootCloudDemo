package com.example.orderservice.domain.service;

import com.example.orderservice.domain.model.Customer;
import com.example.orderservice.domain.model.Money;
import com.example.orderservice.domain.model.OrderLine;
import com.example.orderservice.domain.model.OrderPricing;
import com.example.orderservice.domain.model.PricingPolicy;

import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * Domain service: pricing is not the responsibility of a single OrderLine or
 * of the Order root; it combines customer membership, basket size, shipping
 * and tax rules. Stateless and free of Spring/web/persistence types.
 */
public class OrderPricingService {

    private final PricingPolicy policy;

    public OrderPricingService(PricingPolicy policy) {
        this.policy = Objects.requireNonNull(policy, "policy");
    }

    public OrderPricing price(Customer customer, List<OrderLine> lines) {
        Objects.requireNonNull(customer, "customer");
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("cannot price an empty order");
        }

        String currency = lines.get(0).unitPrice().currency();
        if (!currency.equals(policy.shippingFee().currency())) {
            throw new IllegalArgumentException(
                    "pricing policy is configured for " + policy.shippingFee().currency()
                            + " but the order uses " + currency);
        }

        Money subtotal = subtotal(lines, currency);
        int units = lines.stream()
                .mapToInt(line -> line.quantity().value())
                .sum();

        Money membershipDiscount = subtotal.percent(policy.membershipRateFor(customer.level()));
        Money afterMembership = subtotal.subtract(membershipDiscount);

        Money bulkDiscount = units >= policy.bulkQuantityThreshold()
                ? afterMembership.percent(policy.bulkDiscountRate())
                : Money.zero(currency);

        Money discount = membershipDiscount.add(bulkDiscount);
        Money net = subtotal.subtract(discount);
        Money shipping = net.atLeast(policy.freeShippingThreshold())
                ? Money.zero(currency)
                : policy.shippingFee();
        Money tax = net.add(shipping).percent(policy.taxRate());

        return new OrderPricing(subtotal, discount, shipping, tax);
    }

    private Money subtotal(List<OrderLine> lines, String currency) {
        Money total = Money.zero(currency);
        for (OrderLine line : lines) {
            if (!currency.equals(line.unitPrice().currency())) {
                throw new IllegalArgumentException("order lines must share one currency");
            }
            total = total.add(line.lineTotal());
        }
        return total;
    }
}
