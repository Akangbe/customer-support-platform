package com.supportplatform.note.dto;

import com.supportplatform.note.CustomerNote;

import java.time.Instant;
import java.util.UUID;

public record NoteResponse(
        UUID id,
        UUID customerId,
        UUID conversationId,
        String text,
        UUID authorId,
        String authorName,
        Instant createdAt
) {
    public static NoteResponse from(CustomerNote note, String authorName) {
        return new NoteResponse(note.getId(), note.getCustomerId(), note.getConversationId(), note.getBody(),
                note.getAuthorId(), authorName, note.getCreatedAt());
    }
}
