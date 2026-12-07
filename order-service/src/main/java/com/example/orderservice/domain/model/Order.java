package com.example.orderservice.domain.model;

import com.example.orderservice.domain.event.DomainEvent;
import com.example.orderservice.domain.event.OrderCancelledEvent;
import com.example.orderservice.domain.event.OrderPlacedEvent;
import com.example.orderservice.domain.exception.InvalidOrderStateException;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Aggregate root. It owns the order lifecycle, enforces state transitions and
 * raises domain events; the application layer persists those events through
 * the transactional outbox.
 */
public final class Order {

    private final OrderId id;
    private final CustomerId customerId;
    private final List<OrderLine> lines;
    private final List<OrderNote> notes = new ArrayList<>();   // child ENTITY, owned by this aggregate
    private final Instant placedAt;
    private final OrderPricing pricing;
    private final List<DomainEvent> events = new ArrayList<>();
    private OrderStatus status;
    private Instant cancelledAt;

    private Order(OrderId id, CustomerId customerId, List<OrderLine> lines,
                  Instant placedAt, OrderPricing pricing, OrderStatus status,
                  Instant cancelledAt) {
        this.id = Objects.requireNonNull(id, "id");
        this.customerId = Objects.requireNonNull(customerId, "customerId");
        this.lines = List.copyOf(lines);
        this.placedAt = Objects.requireNonNull(placedAt, "placedAt");
        this.pricing = Objects.requireNonNull(pricing, "pricing");
        this.status = Objects.requireNonNull(status, "status");
        this.cancelledAt = cancelledAt;
    }

    public static Order place(CustomerId customerId, List<OrderLine> lines, OrderPricing pricing) {
        if (customerId == null) {
            throw new IllegalArgumentException("customerId is required");
        }
        if (lines == null || lines.isEmpty()) {
            throw new IllegalArgumentException("an order needs at least one line");
        }
        requireSingleCurrency(lines, pricing);

        Order order = new Order(OrderId.newId(), customerId, lines, Instant.now(),
                pricing, OrderStatus.PLACED, null);
        order.events.add(OrderPlacedEvent.from(order));
        return order;
    }

    /**
     * Rehydration from persistence. Does not raise events.
     */
    public static Order restore(OrderId id, CustomerId customerId, List<OrderLine> lines,
                                Instant placedAt, OrderPricing pricing, OrderStatus status,
                                Instant cancelledAt) {
        return restore(id, customerId, lines, placedAt, pricing, status, cancelledAt, List.of());
    }

    /**
     * Rehydration including child {@link OrderNote} entities. No events raised.
     */
    public static Order restore(OrderId id, CustomerId customerId, List<OrderLine> lines,
                                Instant placedAt, OrderPricing pricing, OrderStatus status,
                                Instant cancelledAt, List<OrderNote> notes) {
        Order order = new Order(id, customerId, lines, placedAt, pricing, status, cancelledAt);
        if (notes != null) {
            order.notes.addAll(notes);
        }
        return order;
    }

    /**
     * Cancelling is allowed once. A cancelled order keeps its lines and
     * pricing as history; stock release is orchestrated by the application.
     */
    public void cancel(String reason) {
        if (status == OrderStatus.CANCELLED) {
            throw new InvalidOrderStateException(id, status, "cancel");
        }
        status = OrderStatus.CANCELLED;
        cancelledAt = Instant.now();
        events.add(OrderCancelledEvent.from(this,
                reason == null || reason.isBlank() ? "customer request" : reason));
    }

    /**
     * Returns pending domain events and clears them, so a retry cannot
     * enqueue the same event twice within the same aggregate instance.
     */
    public List<DomainEvent> pullEvents() {
        List<DomainEvent> pending = List.copyOf(events);
        events.clear();
        return pending;
    }

    public Money total() {
        return pricing.total();
    }

    public OrderId id() {
        return id;
    }

    public CustomerId customerId() {
        return customerId;
    }

    public List<OrderLine> lines() {
        return lines;
    }

    public Instant placedAt() {
        return placedAt;
    }

    public OrderPricing pricing() {
        return pricing;
    }

    public OrderStatus status() {
        return status;
    }

    public Instant cancelledAt() {
        return cancelledAt;
    }

    // ---- Child entity OrderNote, managed only through the Order aggregate root ----

    public List<OrderNote> notes() {
        return List.copyOf(notes);
    }

    public OrderNote addNote(String text) {
        OrderNote note = OrderNote.create(text);
        notes.add(note);
        return note;
    }

    public void rewordNote(OrderNoteId noteId, String newText) {
        findNote(noteId).reword(newText);
    }

    public boolean removeNote(OrderNoteId noteId) {
        return notes.removeIf(note -> note.id().equals(noteId));
    }

    private OrderNote findNote(OrderNoteId noteId) {
        return notes.stream()
                .filter(note -> note.id().equals(noteId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("note " + noteId.value() + " not found"));
    }

    private static void requireSingleCurrency(List<OrderLine> lines, OrderPricing pricing) {
        Objects.requireNonNull(pricing, "pricing");
        String currency = pricing.currency();
        for (OrderLine line : lines) {
            Objects.requireNonNull(line, "line");
            if (!currency.equals(line.unitPrice().currency())) {
                throw new IllegalArgumentException(
                        "order lines and pricing must share a currency");
            }
        }
    }
}
