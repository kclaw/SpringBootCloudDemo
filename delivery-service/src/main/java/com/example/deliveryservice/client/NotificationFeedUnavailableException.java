package com.example.deliveryservice.client;

/** Raised when the upstream notification feed cannot be read. */
public class NotificationFeedUnavailableException extends RuntimeException {

    public NotificationFeedUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
