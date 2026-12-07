package com.example.orderservice.application;

import com.example.orderservice.domain.exception.OrderNotFoundException;
import com.example.orderservice.domain.model.CustomerId;
import com.example.orderservice.domain.model.Order;
import com.example.orderservice.domain.model.OrderId;
import com.example.orderservice.domain.port.OrderRepository;
import com.example.orderservice.domain.service.StockAllocationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cancellation use case: the aggregate guards the transition, stock is
 * released through the domain service, and the cancellation event is written
 * to the outbox in the same transaction.
 */
@Service
public class CancelOrderService {

    private final OrderRepository orders;
    private final StockAllocationService stock;
    private final OrderEventOutbox events;

    public CancelOrderService(OrderRepository orders,
                              StockAllocationService stock,
                              OrderEventOutbox events) {
        this.orders = orders;
        this.stock = stock;
        this.events = events;
    }

    @Transactional
    public OrderCancelledInfo cancel(String orderId, String reason, CustomerId requester, boolean admin) {
        Order order = orders.findById(new OrderId(orderId))
                .orElseThrow(() -> new OrderNotFoundException(orderId));

        // defense in depth: object-level ownership, independently of @PreAuthorize
        if (!admin && !order.customerId().equals(requester)) {
            throw new org.springframework.security.access.AccessDeniedException("not order owner");
        }

        order.cancel(reason);
        stock.releaseAll(order.lines());
        orders.save(order);
        events.publish(order);
        return new OrderCancelledInfo(order.id().value(), order.status().name());
    }

    /** Command-side result; NOT the read model. */
    public record OrderCancelledInfo(String orderId, String status) { }
}
