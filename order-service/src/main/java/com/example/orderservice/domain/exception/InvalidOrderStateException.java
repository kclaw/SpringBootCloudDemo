package com.example.orderservice.domain.exception;

import com.example.orderservice.domain.model.OrderId;
import com.example.orderservice.domain.model.OrderStatus;

public class InvalidOrderStateException extends RuntimeException {

    private final OrderId orderId;
    private final OrderStatus currentStatus;

    public InvalidOrderStateException(OrderId orderId, OrderStatus currentStatus, String action) {
        super("cannot " + action + " order " + orderId.value()
                + " while it is " + currentStatus);
        this.orderId = orderId;
        this.currentStatus = currentStatus;
    }

    public OrderId orderId() {
        return orderId;
    }

    public OrderStatus currentStatus() {
        return currentStatus;
    }
}
