package com.example.orderservice.infrastructure.persistence;

import org.springframework.data.jpa.repository.JpaRepository;

public interface CatalogReadModelRepository extends JpaRepository<CatalogReadModel, String> {
}
