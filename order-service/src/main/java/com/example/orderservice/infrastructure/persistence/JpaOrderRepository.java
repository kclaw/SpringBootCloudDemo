package com.example.orderservice.infrastructure.persistence;

import com.example.orderservice.domain.model.Order;
import com.example.orderservice.domain.model.OrderId;
import com.example.orderservice.domain.port.OrderRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Persistence adapter. Domain aggregates are mapped to JPA entities here,
 * keeping the domain model free of persistence annotations.
 */
@Repository
public class JpaOrderRepository implements OrderRepository {

    private final OrderJpaRepository jpa;
    private final com.example.orderservice.application.OrderProjector orderProjector;

    public JpaOrderRepository(OrderJpaRepository jpa, com.example.orderservice.application.OrderProjector orderProjector) {
        this.jpa = jpa;
        this.orderProjector = orderProjector;
    }

    @Override
    public Order save(Order order) {
        jpa.save(new OrderJpaEntity(order));
        // CQRS: update the separate read model in the same local transaction
        orderProjector.project(order);
        return order;
    }

    @Override
    public Optional<Order> findById(OrderId id) {
        return jpa.findById(id.value()).map(OrderJpaEntity::toDomain);
    }
}
