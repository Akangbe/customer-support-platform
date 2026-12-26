package com.supportplatform.message.dto;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record ForwardAttachmentRequest(@NotNull UUID attachmentId) {
}
