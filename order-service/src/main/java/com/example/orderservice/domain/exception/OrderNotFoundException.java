package com.example.orderservice.domain.exception;

public class OrderNotFoundException extends RuntimeException {

    public OrderNotFoundException(String orderId) {
        super("order " + orderId + " was not found");
    }
}
