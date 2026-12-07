package com.example.orderservice.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * OrderNote: example ENTITY inside the Order aggregate.
 */
class OrderNoteTest {

    private Order order() {
        OrderLine line = new OrderLine(new ProductId("keyboard"), "Keyboard",
                new Quantity(1), new Money(new BigDecimal("49.99"), "USD"));
        Money m = new Money(new BigDecimal("49.99"), "USD");
        OrderPricing pricing = new OrderPricing(m, Money.zero("USD"), Money.zero("USD"), Money.zero("USD"));
        return Order.place(new CustomerId(7), List.of(line), pricing);
    }

    @Test
    void noteHasStableIdentityAndMutableText() {
        Order order = order();
        int totalBefore = order.total().amount().compareTo(BigDecimal.valueOf(49.99));

        OrderNote note = order.addNote("gift wrap");
        OrderNoteId id = note.id();

        assertThat(order.notes()).hasSize(1);
        assertThat(note.text()).isEqualTo("gift wrap");

        order.rewordNote(id, "gift wrap + card");
        OrderNote same = order.notes().get(0);
        assertThat(same.id()).isEqualTo(id);          // same entity...
        assertThat(same.text()).isEqualTo("gift wrap + card"); // ...changed state
        assertThat(same).isEqualTo(note);             // identity-based equality

        // child entity does not affect aggregate invariants/total
        assertThat(order.total().amount()).isEqualByComparingTo("49.99");
        assertThat(totalBefore).isEqualTo(0);
    }

    @Test
    void noteCanBeRemovedAndRewordingUnknownFails() {
        Order order = order();
        OrderNote note = order.addNote("leave at door");

        assertThat(order.removeNote(note.id())).isTrue();
        assertThat(order.notes()).isEmpty();
        assertThatThrownBy(() -> order.rewordNote(note.id(), "x"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("not found");
    }

    @Test
    void blankNoteRejected() {
        Order order = order();
        assertThatThrownBy(() -> order.addNote("  ")).isInstanceOf(IllegalArgumentException.class);
    }
}
