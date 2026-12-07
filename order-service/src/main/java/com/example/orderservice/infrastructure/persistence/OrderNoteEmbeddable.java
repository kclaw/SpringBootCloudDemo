package com.example.orderservice.infrastructure.persistence;

import com.example.orderservice.domain.model.OrderNote;
import com.example.orderservice.domain.model.OrderNoteId;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.time.Instant;

/**
 * Persistence mapping for the child {@link OrderNote} entity. There is no
 * standalone repository; notes are stored inside the Order aggregate.
 */
@Embeddable
public class OrderNoteEmbeddable {

    @Column(name = "note_id", nullable = false, length = 36)
    private String noteId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String text;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected OrderNoteEmbeddable() {
    }

    public OrderNoteEmbeddable(OrderNote note) {
        this.noteId = note.id().value();
        this.text = note.text();
        this.createdAt = note.createdAt();
    }

    public OrderNote toDomain() {
        return OrderNote.restore(new OrderNoteId(noteId), text, createdAt);
    }
}
