package com.example.orderservice.infrastructure.persistence;

import com.example.orderservice.domain.model.CustomerId;
import com.example.orderservice.domain.model.Money;
import com.example.orderservice.domain.model.Order;
import com.example.orderservice.domain.model.OrderId;
import com.example.orderservice.domain.model.OrderLine;
import com.example.orderservice.domain.model.OrderNote;
import com.example.orderservice.domain.model.OrderPricing;
import com.example.orderservice.domain.model.OrderStatus;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "orders")
public class OrderJpaEntity {

    @Id
    @Column(length = 36)
    private String id;

    @Column(nullable = false)
    private long customerId;

    @Column(nullable = false)
    private Instant placedAt;

    @Column(nullable = false, length = 20)
    private String status;

    // Pricing snapshot. Nullable so ddl-auto=update can add these columns to
    // an existing database; toDomain() rebuilds a sensible value if absent.
    @Column(name = "subtotal_amount", precision = 19, scale = 2)
    private BigDecimal subtotalAmount;

    @Column(name = "discount_amount", precision = 19, scale = 2)
    private BigDecimal discountAmount;

    @Column(name = "shipping_amount", precision = 19, scale = 2)
    private BigDecimal shippingAmount;

    @Column(name = "tax_amount", precision = 19, scale = 2)
    private BigDecimal taxAmount;

    @Column(length = 3)
    private String currency;

    private Instant cancelledAt;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "order_lines", joinColumns = @JoinColumn(name = "order_id"))
    @OrderColumn(name = "line_no")
    private List<OrderLineEmbeddable> lines = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "order_notes", joinColumns = @JoinColumn(name = "order_id"))
    private List<OrderNoteEmbeddable> notes = new ArrayList<>();

    protected OrderJpaEntity() {
    }

    public OrderJpaEntity(Order order) {
        this.id = order.id().value();
        this.customerId = order.customerId().value();
        this.placedAt = order.placedAt();
        this.status = order.status().name();
        this.cancelledAt = order.cancelledAt();

        OrderPricing pricing = order.pricing();
        this.subtotalAmount = pricing.subtotal().amount();
        this.discountAmount = pricing.discount().amount();
        this.shippingAmount = pricing.shipping().amount();
        this.taxAmount = pricing.tax().amount();
        this.currency = pricing.currency();

        this.lines = order.lines().stream().map(OrderLineEmbeddable::new).toList();
        this.notes = order.notes().stream().map(OrderNoteEmbeddable::new).toList();
    }

    public Order toDomain() {
        List<OrderLine> domainLines = lines.stream()
                .map(OrderLineEmbeddable::toDomain)
                .toList();

        String orderCurrency = currency != null
                ? currency
                : domainLines.stream()
                        .findFirst()
                        .map(line -> line.unitPrice().currency())
                        .orElse("USD");
        Money zero = Money.zero(orderCurrency);
        Money subtotal = subtotalAmount != null
                ? new Money(subtotalAmount, orderCurrency)
                : domainLines.stream()
                        .map(OrderLine::lineTotal)
                        .reduce(zero, Money::add);

        OrderPricing pricing = new OrderPricing(
                subtotal,
                discountAmount != null ? new Money(discountAmount, orderCurrency) : zero,
                shippingAmount != null ? new Money(shippingAmount, orderCurrency) : zero,
                taxAmount != null ? new Money(taxAmount, orderCurrency) : zero);

        return Order.restore(
                new OrderId(id),
                new CustomerId(customerId),
                domainLines,
                placedAt,
                pricing,
                OrderStatus.valueOf(status),
                cancelledAt,
                notes.stream().map(OrderNoteEmbeddable::toDomain).toList());
    }
}
