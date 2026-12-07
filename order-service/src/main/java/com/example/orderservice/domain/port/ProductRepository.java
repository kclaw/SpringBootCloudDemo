package com.example.orderservice.domain.port;

import com.example.orderservice.domain.model.Product;
import com.example.orderservice.domain.model.ProductId;

import java.util.List;
import java.util.Optional;

/**
 * Catalog + stock port owned by the domain. In this demo the adapter is a
 * local table; in a larger system it could be an ACL over a catalog service.
 */
public interface ProductRepository {

    Optional<Product> findById(ProductId id);

    List<Product> findAll();

    Product save(Product product);
}
