package com.supportplatform.message.dto;

import com.supportplatform.message.Message;
import com.supportplatform.message.MessageDirection;
import com.supportplatform.message.MessageStatus;
import com.supportplatform.storage.Attachment;

import java.time.Instant;
import java.util.UUID;

public record MessageResponse(
        UUID id,
        UUID conversationId,
        MessageDirection direction,
        MessageStatus status,
        String body,
        UUID senderUserId,
        UUID attachmentId,
        AttachmentInfo attachment,
        String failureReason,
        Instant createdAt
) {
    /** What a chat needs to draw the file. The link to open it comes from {@code GET /attachments/{id}}. */
    public record AttachmentInfo(String fileName, String contentType, long sizeBytes) {
    }

    /** {@code attachment} is the message's file, or null when it has none. */
    public static MessageResponse from(Message message, Attachment attachment) {
        return new MessageResponse(
                message.getId(),
                message.getConversationId(),
                message.getDirection(),
                message.getStatus(),
                message.getBody(),
                message.getSenderUserId(),
                attachment == null ? null : attachment.getId(),
                attachment == null ? null
                        : new AttachmentInfo(attachment.getDisplayName(), attachment.getContentType(), attachment.getSizeBytes()),
                message.getFailureReason(),
                message.getCreatedAt()
        );
    }
}
