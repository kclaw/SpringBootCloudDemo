package com.example.orderservice.infrastructure.persistence;

import com.example.orderservice.domain.model.OrderNote;
import jakarta.persistence.Embeddable;

import java.time.Instant;

@Embeddable
public class OrderNoteReadModel {

    private String noteId;
    private String text;
    private Instant createdAt;

    protected OrderNoteReadModel() { }

    public static OrderNoteReadModel from(OrderNote note) {
        OrderNoteReadModel m = new OrderNoteReadModel();
        m.noteId = note.id().value();
        m.text = note.text();
        m.createdAt = note.createdAt();
        return m;
    }

    public String getNoteId() { return noteId; }
    public String getText() { return text; }
    public Instant getCreatedAt() { return createdAt; }
}
