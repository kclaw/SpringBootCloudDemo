package com.example.orderservice.domain.service;

import com.example.orderservice.domain.exception.UnknownProductException;
import com.example.orderservice.domain.model.OrderLine;
import com.example.orderservice.domain.model.Product;
import com.example.orderservice.domain.model.ProductId;
import com.example.orderservice.domain.port.ProductRepository;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Domain service spanning several Product aggregates: reserving stock for a
 * basket is all-or-nothing at the transaction boundary, and lines are sorted
 * by product id to keep lock acquisition deterministic.
 */
public class StockAllocationService {

    private final ProductRepository products;

    public StockAllocationService(ProductRepository products) {
        this.products = Objects.requireNonNull(products, "products");
    }

    public void reserveAll(List<OrderLine> lines) {
        for (OrderLine line : sorted(lines)) {
            Product product = load(line.productId());
            product.reserve(line.quantity());
            products.save(product);
        }
    }

    public void releaseAll(List<OrderLine> lines) {
        for (OrderLine line : sorted(lines)) {
            Product product = load(line.productId());
            product.release(line.quantity());
            products.save(product);
        }
    }

    private Product load(ProductId productId) {
        return products.findById(productId)
                .orElseThrow(() -> new UnknownProductException(productId));
    }

    private List<OrderLine> sorted(List<OrderLine> lines) {
        Objects.requireNonNull(lines, "lines");
        return lines.stream()
                .sorted(Comparator.comparing(line -> line.productId().value()))
                .toList();
    }
}
