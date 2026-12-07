package com.example.orderservice.domain.service;

import com.example.orderservice.domain.exception.InsufficientStockException;
import com.example.orderservice.domain.exception.UnknownProductException;
import com.example.orderservice.domain.model.Money;
import com.example.orderservice.domain.model.OrderLine;
import com.example.orderservice.domain.model.Product;
import com.example.orderservice.domain.model.ProductId;
import com.example.orderservice.domain.model.Quantity;
import com.example.orderservice.domain.port.ProductRepository;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StockAllocationServiceTest {

    private final InMemoryProducts products = new InMemoryProducts();
    private final StockAllocationService stock = new StockAllocationService(products);

    @Test
    void reservesAndReleasesAcrossProducts() {
        products.put(product("keyboard", 5));
        products.put(product("mouse", 5));

        List<OrderLine> lines = List.of(
                line("keyboard", 2),
                line("mouse", 1));

        stock.reserveAll(lines);
        assertThat(products.available("keyboard")).isEqualTo(3);
        assertThat(products.available("mouse")).isEqualTo(4);

        stock.releaseAll(lines);
        assertThat(products.available("keyboard")).isEqualTo(5);
        assertThat(products.available("mouse")).isEqualTo(5);
    }

    @Test
    void unknownProductFails() {
        assertThatThrownBy(() -> stock.reserveAll(List.of(line("ghost", 1))))
                .isInstanceOf(UnknownProductException.class);
    }

    @Test
    void insufficientStockFails() {
        products.put(product("keyboard", 1));
        assertThatThrownBy(() -> stock.reserveAll(List.of(line("keyboard", 2))))
                .isInstanceOf(InsufficientStockException.class);
    }

    private Product product(String id, int available) {
        return Product.create(new ProductId(id), id, new Money(new BigDecimal("10.00"), "USD"), available);
    }

    private OrderLine line(String productId, int quantity) {
        return new OrderLine(new ProductId(productId), productId, new Quantity(quantity),
                new Money(new BigDecimal("10.00"), "USD"));
    }

    /**
     * In-memory port implementation. findById returns a copy, mirroring the
     * JPA adapter, so reserve()+save() ordering matches production.
     */
    static final class InMemoryProducts implements ProductRepository {
        private final Map<String, Product> map = new HashMap<>();

        void put(Product product) {
            map.put(product.id().value(), product);
        }

        int available(String id) {
            return findById(new ProductId(id)).orElseThrow().available();
        }

        @Override
        public Optional<Product> findById(ProductId id) {
            Product p = map.get(id.value());
            if (p == null) {
                return Optional.empty();
            }
            return Optional.of(Product.restore(p.id(), p.name(), p.price(), p.available()));
        }

        @Override
        public List<Product> findAll() {
            return List.copyOf(map.values());
        }

        @Override
        public Product save(Product product) {
            map.put(product.id().value(), product);
            return product;
        }
    }
}
