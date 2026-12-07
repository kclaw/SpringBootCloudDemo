package com.example.orderservice.application;

import com.example.orderservice.domain.exception.OrderNotFoundException;
import com.example.orderservice.domain.model.OrderId;
import com.example.orderservice.infrastructure.persistence.OrderReadModel;
import com.example.orderservice.infrastructure.persistence.OrderReadModelRepository;
import com.example.orderservice.interfaces.rest.OrderResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * CQRS query side. Reads ONLY the denormalized read model; never the write
 * `orders` / `order_lines` / `order_notes` tables. Separate from commands.
 */
@Service
public class OrderQueryService {

    private final OrderReadModelRepository readModels;

    public OrderQueryService(OrderReadModelRepository readModels) {
        this.readModels = readModels;
    }

    @Transactional(readOnly = true)
    public OrderResponse findById(String orderId) {
        OrderReadModel model = readModels.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException(orderId));
        return OrderResponse.from(model);
    }

    @Transactional(readOnly = true)
    public List<OrderResponse> findAll() {
        return readModels.findAll().stream().map(OrderResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public boolean exists(OrderId id) {
        return readModels.existsById(id.value());
    }
}
