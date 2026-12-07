package com.example.orderservice.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * CQRS query-side repository. Does NOT expose mutation; only reads.
 * Separate from {@code OrderRepository} (write side).
 */
public interface OrderReadModelRepository extends JpaRepository<OrderReadModel, String> {
}
