package com.supportplatform.conversation;

import java.util.UUID;

/**
 * A conversation was closed. Published inside the closing transaction, so a
 * listener's own writes commit or roll back with it. The ordering bot uses
 * it to forget the chat, so a customer who writes again starts afresh.
 */
public record ConversationClosedEvent(UUID tenantId, UUID conversationId) {
}
