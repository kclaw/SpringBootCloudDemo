package com.example.orderservice.domain.exception;

import com.example.orderservice.domain.model.CustomerId;

public class InactiveCustomerException extends RuntimeException {

    public InactiveCustomerException(CustomerId id) {
        super("customer " + id.value() + " is inactive and cannot place orders");
    }
}
