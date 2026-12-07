package com.example.orderservice.domain.model;

import java.util.Objects;
import java.util.UUID;

/**
 * Value object identifying an {@link OrderNote} inside an order.
 */
public record OrderNoteId(String value) {

    public OrderNoteId {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("noteId must not be blank");
        }
    }

    public static OrderNoteId newId() {
        return new OrderNoteId(UUID.randomUUID().toString());
    }
}
