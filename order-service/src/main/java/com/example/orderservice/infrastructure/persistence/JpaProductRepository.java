package com.example.orderservice.infrastructure.persistence;

import com.example.orderservice.domain.model.Product;
import com.example.orderservice.domain.model.ProductId;
import com.example.orderservice.domain.port.ProductRepository;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public class JpaProductRepository implements ProductRepository {

    private final ProductJpaRepository jpa;
    private final com.example.orderservice.application.CatalogProjector catalogProjector;

    public JpaProductRepository(ProductJpaRepository jpa, com.example.orderservice.application.CatalogProjector catalogProjector) {
        this.jpa = jpa;
        this.catalogProjector = catalogProjector;
    }

    @Override
    public Optional<Product> findById(ProductId id) {
        return jpa.findById(id.value()).map(ProductJpaEntity::toDomain);
    }

    @Override
    public List<Product> findAll() {
        return jpa.findAll(Sort.by("name")).stream()
                .map(ProductJpaEntity::toDomain)
                .toList();
    }

    @Override
    public Product save(Product product) {
        ProductJpaEntity entity = jpa.findById(product.id().value())
                .map(existing -> {
                    existing.updateFrom(product);
                    return existing;
                })
                .orElseGet(() -> new ProductJpaEntity(product));
        jpa.save(entity);
        // CQRS: update the separate read model in the same local transaction
        catalogProjector.project(product);
        return product;
    }
}
