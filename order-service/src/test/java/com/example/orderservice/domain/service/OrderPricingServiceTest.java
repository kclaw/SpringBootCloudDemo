package com.example.orderservice.domain.service;

import com.example.orderservice.domain.model.Customer;
import com.example.orderservice.domain.model.CustomerId;
import com.example.orderservice.domain.model.MembershipLevel;
import com.example.orderservice.domain.model.Money;
import com.example.orderservice.domain.model.OrderLine;
import com.example.orderservice.domain.model.OrderPricing;
import com.example.orderservice.domain.model.PricingPolicy;
import com.example.orderservice.domain.model.ProductId;
import com.example.orderservice.domain.model.Quantity;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class OrderPricingServiceTest {

    private final OrderPricingService pricing =
            new OrderPricingService(PricingPolicy.standardUsd());

    @Test
    void appliesMembershipDiscountFreeShippingAndTax() {
        Customer plus = customer(MembershipLevel.PLUS);
        List<OrderLine> lines = List.of(
                line("keyboard", 2, "49.99"),
                line("mouse", 1, "19.50"));

        OrderPricing result = pricing.price(plus, lines);

        assertThat(result.subtotal().amount()).isEqualByComparingTo("119.48");
        assertThat(result.discount().amount()).isEqualByComparingTo("5.97");   // PLUS 5%
        assertThat(result.shipping().amount()).isEqualByComparingTo("0.00");   // net >= 100
        assertThat(result.tax().amount()).isEqualByComparingTo("9.08");        // 8% of 113.51
        assertThat(result.total().amount()).isEqualByComparingTo("122.59");
    }

    @Test
    void chargesShippingOnSmallBasicOrder() {
        Customer basic = customer(MembershipLevel.BASIC);
        OrderPricing result = pricing.price(basic, List.of(line("keyboard", 1, "49.99")));

        assertThat(result.discount().amount()).isEqualByComparingTo("0.00");
        assertThat(result.shipping().amount()).isEqualByComparingTo("9.99");
        assertThat(result.tax().amount()).isEqualByComparingTo("4.80");   // 8% of 59.98
        assertThat(result.total().amount()).isEqualByComparingTo("64.78");
    }

    @Test
    void premiumDiscountPlusBulkDiscountStack() {
        Customer premium = customer(MembershipLevel.PREMIUM);
        OrderPricing result = pricing.price(premium, List.of(line("keyboard", 10, "49.99")));

        assertThat(result.subtotal().amount()).isEqualByComparingTo("499.90");
        // 10% membership on 499.90 = 49.99; 3% bulk on remaining 449.91 = 13.50
        assertThat(result.discount().amount()).isEqualByComparingTo("63.49");
        assertThat(result.shipping().amount()).isEqualByComparingTo("0.00");
        assertThat(result.total().amount()).isEqualByComparingTo("471.32");
    }

    private Customer customer(MembershipLevel level) {
        return new Customer(new CustomerId(7), "Customer", level, true);
    }

    private OrderLine line(String productId, int quantity, String unitPrice) {
        return new OrderLine(
                new ProductId(productId),
                productId,
                new Quantity(quantity),
                new Money(new BigDecimal(unitPrice), "USD"));
    }
}
