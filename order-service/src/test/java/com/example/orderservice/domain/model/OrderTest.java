package com.example.orderservice.domain.model;

import com.example.orderservice.domain.event.DomainEvent;
import com.example.orderservice.domain.event.OrderCancelledEvent;
import com.example.orderservice.domain.event.OrderPlacedEvent;
import com.example.orderservice.domain.exception.InvalidOrderStateException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OrderTest {

    private static final Money USD_49_99 = new Money(new BigDecimal("49.99"), "USD");
    private static final Money USD_19_50 = new Money(new BigDecimal("19.50"), "USD");

    @Test
    void placesOrderWithPricedSnapshotAndRaisesOrderPlaced() {
        Order order = placeExampleOrder();

        assertThat(order.status()).isEqualTo(OrderStatus.PLACED);
        assertThat(order.lines()).hasSize(2);
        assertThat(order.total().amount()).isEqualByComparingTo("127.48");

        List<DomainEvent> events = order.pullEvents();
        assertThat(events).hasSize(1);
        assertThat(events.get(0)).isInstanceOf(OrderPlacedEvent.class);
        assertThat(events.get(0).eventType()).isEqualTo("OrderPlaced");
        assertThat(events.get(0).aggregateType()).isEqualTo("Order");
        assertThat(events.get(0).aggregateId()).isEqualTo(order.id().value());
    }

    @Test
    void pullEventsClearsPendingEvents() {
        Order order = placeExampleOrder();
        order.pullEvents();
        assertThat(order.pullEvents()).isEmpty();
    }

    @Test
    void rejectsEmptyOrders() {
        assertThatThrownBy(() -> Order.place(new CustomerId(1), List.of(), zeroPricing("USD")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("at least one line");
    }

    @Test
    void cancellingRaisesOrderCancelledOnce() {
        Order order = placeExampleOrder();
        order.pullEvents(); // clear OrderPlaced

        order.cancel("changed my mind");

        assertThat(order.status()).isEqualTo(OrderStatus.CANCELLED);
        assertThat(order.cancelledAt()).isNotNull();
        List<DomainEvent> events = order.pullEvents();
        assertThat(events).hasSize(1);
        assertThat(events.get(0)).isInstanceOf(OrderCancelledEvent.class);
        OrderCancelledEvent cancelled = (OrderCancelledEvent) events.get(0);
        assertThat(cancelled.reason()).isEqualTo("changed my mind");
        assertThat(cancelled.eventType()).isEqualTo("OrderCancelled");

        // the order keeps its lines/pricing as history
        assertThat(order.total().amount()).isEqualByComparingTo("127.48");
    }

    @Test
    void cannotCancelTwice() {
        Order order = placeExampleOrder();
        order.cancel("once");
        assertThatThrownBy(() -> order.cancel("twice"))
                .isInstanceOf(InvalidOrderStateException.class)
                .hasMessageContaining("CANCELLED");
    }

    private Order placeExampleOrder() {
        List<OrderLine> lines = List.of(
                new OrderLine(new ProductId("keyboard"), "Mechanical Keyboard",
                        new Quantity(2), USD_49_99),
                new OrderLine(new ProductId("mouse"), "Wireless Mouse",
                        new Quantity(1), USD_19_50));
        // subtotal 119.48 + tax 8.00 -> total 127.48 (no discount/shipping here)
        OrderPricing pricing = new OrderPricing(
                new Money(new BigDecimal("119.48"), "USD"),
                new Money(BigDecimal.ZERO, "USD"),
                new Money(BigDecimal.ZERO, "USD"),
                new Money(new BigDecimal("8.00"), "USD"));
        return Order.place(new CustomerId(1), lines, pricing);
    }

    private OrderPricing zeroPricing(String currency) {
        Money zero = Money.zero(currency);
        return new OrderPricing(zero, zero, zero, zero);
    }
}
