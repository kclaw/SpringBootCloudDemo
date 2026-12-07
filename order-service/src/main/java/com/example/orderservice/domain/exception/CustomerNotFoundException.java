package com.example.orderservice.domain.exception;

import com.example.orderservice.domain.model.CustomerId;

public class CustomerNotFoundException extends RuntimeException {

    public CustomerNotFoundException(CustomerId id) {
        super("customer " + id.value() + " not found");
    }
}
