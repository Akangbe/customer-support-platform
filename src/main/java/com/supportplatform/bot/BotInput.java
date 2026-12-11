package com.supportplatform.bot;

import com.supportplatform.message.InboundMessageRecorded;

import java.util.UUID;

/** What the customer just did, as the bot sees it. */
public record BotInput(UUID tenantId, UUID conversationId, UUID customerId, InboundMessageRecorded.Kind kind,
                       String text, String replyId, UUID attachmentId) {

    public static BotInput from(InboundMessageRecorded event) {
        return new BotInput(event.tenantId(), event.conversationId(), event.customerId(), event.kind(),
                event.text() == null ? "" : event.text().trim(), event.replyId(), event.attachmentId());
    }
}
