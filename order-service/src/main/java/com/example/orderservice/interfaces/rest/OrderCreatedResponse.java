package com.example.orderservice.interfaces.rest;

/** CQRS command response: accepted command + id, NOT a read model. */
public record OrderCreatedResponse(String orderId, String status, String location) {
}
