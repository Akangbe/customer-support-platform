package com.supportplatform.conversation;

import java.util.UUID;

/** A conversation was given to an agent. {@code actingUserId} is who did it, and equals the assignee for a self-claim. */
public record ConversationAssignedEvent(UUID tenantId, UUID conversationId, UUID assigneeId, UUID actingUserId) {
}
