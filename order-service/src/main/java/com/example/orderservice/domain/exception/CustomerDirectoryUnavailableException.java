package com.example.orderservice.domain.exception;

public class CustomerDirectoryUnavailableException extends RuntimeException {

    public CustomerDirectoryUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
