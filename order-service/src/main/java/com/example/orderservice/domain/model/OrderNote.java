package com.example.orderservice.domain.model;

import java.time.Instant;
import java.util.Objects;

/**
 * EXAMPLE ENTITY INSIDE AN AGGREGATE.
 *
 * Unlike {@link OrderLine} (a value object), an OrderNote has:
 *  - its own stable identity ({@link OrderNoteId}) independent of its text;
 *  - mutable state ({@link #reword(String)}) while remaining the same note;
 *  - a lifecycle inside the {@link Order} aggregate (added / reworded / removed).
 *
 * It has no separate repository and no separate aggregate boundary: Order is
 * the aggregate root; persistence is owned by Order.
 */
public final class OrderNote {

    private final OrderNoteId id;
    private String text;
    private final Instant createdAt;

    private OrderNote(OrderNoteId id, String text, Instant createdAt) {
        this.id = Objects.requireNonNull(id, "id");
        requireText(text);
        this.text = text.trim();
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }

    public static OrderNote create(String text) {
        return new OrderNote(OrderNoteId.newId(), text, Instant.now());
    }

    public static OrderNote restore(OrderNoteId id, String text, Instant createdAt) {
        return new OrderNote(id, text, createdAt);
    }

    /** Mutable state; identity ({@link #id()}) does not change. */
    void reword(String newText) {
        requireText(newText);
        this.text = newText.trim();
    }

    public OrderNoteId id() {
        return id;
    }

    public String text() {
        return text;
    }

    public Instant createdAt() {
        return createdAt;
    }

    /** Entity equality is by identity, not by field values. */
    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof OrderNote other)) {
            return false;
        }
        return id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }

    @Override
    public String toString() {
        return "OrderNote[" + id.value() + ": " + text + "]";
    }

    private static void requireText(String text) {
        if (text == null || text.isBlank()) {
            throw new IllegalArgumentException("note text must not be blank");
        }
    }
}
