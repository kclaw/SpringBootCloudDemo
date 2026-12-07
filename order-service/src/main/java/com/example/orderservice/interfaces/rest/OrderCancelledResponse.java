package com.example.orderservice.interfaces.rest;

/** CQRS command response: command accepted + orderId, NOT a read model. */
public record OrderCancelledResponse(String orderId, String status) {
}
