package com.example.orderservice.application;

import com.example.orderservice.domain.model.Money;
import com.example.orderservice.infrastructure.persistence.CatalogReadModel;
import com.example.orderservice.infrastructure.persistence.CatalogReadModelRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * CQRS query side. Reads {@code catalog_read_model}, NOT {@code catalog_products}
 * (the write table used by commands/inventory). 
 */
@Service
public class CatalogQueryService {

    private final CatalogReadModelRepository readModels;

    public CatalogQueryService(CatalogReadModelRepository readModels) {
        this.readModels = readModels;
    }

    @Transactional(readOnly = true)
    public List<CatalogItem> findAll() {
        return readModels.findAll().stream()
                .map(CatalogItem::from)
                .toList();
    }

    public record CatalogItem(String productId, String name, Money unitPrice, int available) {
        static CatalogItem from(CatalogReadModel model) {
            return new CatalogItem(
                    model.getProductId(),
                    model.getName(),
                    new Money(model.getPriceAmount(), model.getCurrency()),
                    model.getAvailable());
        }
    }
}
