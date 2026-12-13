package com.supportplatform.bot;

import java.util.UUID;

/** The bot stopped answering a chat because a person is needed. */
public record BotHandedOffEvent(UUID tenantId, UUID conversationId) {
}
