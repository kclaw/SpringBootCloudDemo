package com.example.orderservice.infrastructure.persistence;

import com.example.orderservice.domain.model.OrderStatus;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * CQRS read model. Separate from {@code orders}/{@code order_lines}/{@code order_notes}
 * write tables. Denormalized for querying; no domain invariants; projected by OrderProjector.
 */
@Entity
@Table(name = "order_read_model")
public class OrderReadModel {

    @Id
    @Column(name = "order_id", length = 36)
    private String orderId;

    @Column(nullable = false)
    private long customerId;

    @Column(nullable = false, length = 20)
    private String status = OrderStatus.PLACED.name();

    private Instant placedAt;
    private Instant cancelledAt;

    @Column(precision = 19, scale = 2)
    private BigDecimal subtotal = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2)
    private BigDecimal discount = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2)
    private BigDecimal shipping = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2)
    private BigDecimal tax = BigDecimal.ZERO;
    @Column(precision = 19, scale = 2)
    private BigDecimal total = BigDecimal.ZERO;
    @Column(length = 3)
    private String currency = "USD";

    @ElementCollection(fetch = FetchType.EAGER)
    private List<OrderLineReadModel> lines = new ArrayList<>();

    @ElementCollection(fetch = FetchType.EAGER)
    private List<OrderNoteReadModel> notes = new ArrayList<>();

    protected OrderReadModel() { }

    public static OrderReadModel from(com.example.orderservice.domain.model.Order order) {
        OrderReadModel m = new OrderReadModel();
        m.orderId = order.id().value();
        m.customerId = order.customerId().value();
        m.status = order.status().name();
        m.placedAt = order.placedAt();
        m.cancelledAt = order.cancelledAt();
        m.subtotal = order.pricing().subtotal().amount();
        m.discount = order.pricing().discount().amount();
        m.shipping = order.pricing().shipping().amount();
        m.tax = order.pricing().tax().amount();
        m.total = order.total().amount();
        m.currency = order.total().currency();
        m.lines = order.lines().stream().map(OrderLineReadModel::from).toList();
        m.notes = order.notes().stream().map(OrderNoteReadModel::from).toList();
        return m;
    }

    // getters (read side)
    public String getOrderId() { return orderId; }
    public long getCustomerId() { return customerId; }
    public String getStatus() { return status; }
    public Instant getPlacedAt() { return placedAt; }
    public Instant getCancelledAt() { return cancelledAt; }
    public BigDecimal getSubtotal() { return subtotal; }
    public BigDecimal getDiscount() { return discount; }
    public BigDecimal getShipping() { return shipping; }
    public BigDecimal getTax() { return tax; }
    public BigDecimal getTotal() { return total; }
    public String getCurrency() { return currency; }
    public List<OrderLineReadModel> getLines() { return lines; }
    public List<OrderNoteReadModel> getNotes() { return notes; }
}
