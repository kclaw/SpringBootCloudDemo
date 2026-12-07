package com.example.orderservice.infrastructure.persistence;

import com.example.orderservice.domain.model.OrderLine;
import jakarta.persistence.Embeddable;

import java.math.BigDecimal;

@Embeddable
public class OrderLineReadModel {

    private String productId;
    private String productName;
    private int quantity;
    private BigDecimal unitPrice;
    private BigDecimal lineTotal;
    private String currency;

    protected OrderLineReadModel() { }

    public static OrderLineReadModel from(OrderLine line) {
        OrderLineReadModel m = new OrderLineReadModel();
        m.productId = line.productId().value();
        m.productName = line.productName();
        m.quantity = line.quantity().value();
        m.unitPrice = line.unitPrice().amount();
        m.lineTotal = line.lineTotal().amount();
        m.currency = line.unitPrice().currency();
        return m;
    }

    public String getProductId() { return productId; }
    public String getProductName() { return productName; }
    public int getQuantity() { return quantity; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public BigDecimal getLineTotal() { return lineTotal; }
    public String getCurrency() { return currency; }
}
