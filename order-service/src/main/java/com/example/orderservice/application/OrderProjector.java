package com.example.orderservice.application;

import com.example.orderservice.infrastructure.persistence.OrderReadModelRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * CQRS projection. Updates the read model. Commands never read through this;
 * queries never read write tables. Synchronous, in-transaction projection in
 * this demo; integration events still go async via the transactional outbox.
 */
@Component
public class OrderProjector {

    private final OrderReadModelRepository readModels;

    public OrderProjector(OrderReadModelRepository readModels) {
        this.readModels = readModels;
    }

    @Transactional
    public void project(com.example.orderservice.domain.model.Order order) {
        readModels.save(com.example.orderservice.infrastructure.persistence.OrderReadModel.from(order));
    }
}
