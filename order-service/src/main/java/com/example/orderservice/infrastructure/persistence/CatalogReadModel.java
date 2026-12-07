package com.example.orderservice.infrastructure.persistence;

import com.example.orderservice.domain.model.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;

/** CQRS read model for the catalog; separate from {@code catalog_products} write table. */
@Entity
@Table(name = "catalog_read_model")
public class CatalogReadModel {

    @Id
    @Column(name = "product_id", length = 64)
    private String productId;

    @Column(nullable = false)
    private String name;

    @Column(name = "price_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal priceAmount;

    @Column(nullable = false, length = 3)
    private String currency = "USD";

    @Column(nullable = false)
    private int available;

    protected CatalogReadModel() { }

    public static CatalogReadModel from(Product product) {
        CatalogReadModel m = new CatalogReadModel();
        m.productId = product.id().value();
        m.name = product.name();
        m.priceAmount = product.price().amount();
        m.currency = product.price().currency();
        m.available = product.available();
        return m;
    }

    public String getProductId() { return productId; }
    public String getName() { return name; }
    public BigDecimal getPriceAmount() { return priceAmount; }
    public String getCurrency() { return currency; }
    public int getAvailable() { return available; }
}
