package com.example.orderservice.infrastructure.persistence;

import com.example.orderservice.domain.model.Money;
import com.example.orderservice.domain.model.OrderLine;
import com.example.orderservice.domain.model.ProductId;
import com.example.orderservice.domain.model.Quantity;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.math.BigDecimal;

@Embeddable
public class OrderLineEmbeddable {

    @Column(nullable = false, length = 64)
    private String productId;

    // Nullable for schemas created before the catalog was introduced.
    @Column(length = 120)
    private String productName;

    @Column(nullable = false)
    private int quantity;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal unitPrice;

    @Column(nullable = false, length = 3)
    private String currency;

    protected OrderLineEmbeddable() {
    }

    public OrderLineEmbeddable(OrderLine line) {
        this.productId = line.productId().value();
        this.productName = line.productName();
        this.quantity = line.quantity().value();
        this.unitPrice = line.unitPrice().amount();
        this.currency = line.unitPrice().currency();
    }

    public OrderLine toDomain() {
        return new OrderLine(
                new ProductId(productId),
                productName != null ? productName : productId,
                new Quantity(quantity),
                new Money(unitPrice, currency));
    }
}
