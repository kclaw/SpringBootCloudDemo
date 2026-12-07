package com.example.orderservice.application;

import com.example.orderservice.domain.model.Product;
import com.example.orderservice.infrastructure.persistence.CatalogReadModel;
import com.example.orderservice.infrastructure.persistence.CatalogReadModelRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** CQRS projection for catalog/inventory read model. */
@Component
public class CatalogProjector {

    private final CatalogReadModelRepository readModels;

    public CatalogProjector(CatalogReadModelRepository readModels) {
        this.readModels = readModels;
    }

    @Transactional
    public void project(Product product) {
        readModels.save(CatalogReadModel.from(product));
    }
}
