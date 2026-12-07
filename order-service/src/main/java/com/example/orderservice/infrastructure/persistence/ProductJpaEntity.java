package com.example.orderservice.infrastructure.persistence;

import com.example.orderservice.domain.model.Money;
import com.example.orderservice.domain.model.Product;
import com.example.orderservice.domain.model.ProductId;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;

/**
 * Persistence model for the Product aggregate (catalog + stock).
 * Kept separate from the domain class like the Order mapping.
 */
@Entity
@Table(name = "catalog_products")
public class ProductJpaEntity {

    @Id
    @Column(name = "product_id", length = 64)
    private String productId;

    @Column(nullable = false, length = 120)
    private String name;

    @Column(name = "price_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal priceAmount;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(nullable = false)
    private int available;

    @Version
    private long version;

    protected ProductJpaEntity() {
    }

    public ProductJpaEntity(Product product) {
        this.productId = product.id().value();
        this.name = product.name();
        this.priceAmount = product.price().amount();
        this.currency = product.price().currency();
        this.available = product.available();
    }

    public void updateFrom(Product product) {
        this.name = product.name();
        this.priceAmount = product.price().amount();
        this.currency = product.price().currency();
        this.available = product.available();
    }

    public Product toDomain() {
        return Product.restore(
                new ProductId(productId),
                name,
                new Money(priceAmount, currency),
                available);
    }

    public String getProductId() {
        return productId;
    }
}
