package com.supportplatform.note.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.UUID;

public record CreateNoteRequest(@NotBlank @Size(max = 4000) String text, UUID conversationId) {
}
