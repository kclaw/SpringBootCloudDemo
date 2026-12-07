package com.example.orderservice.domain.port;

import com.example.orderservice.domain.model.Order;
import com.example.orderservice.domain.model.OrderId;

import java.util.Optional;

public interface OrderRepository {

    Order save(Order order);

    Optional<Order> findById(OrderId id);
}
