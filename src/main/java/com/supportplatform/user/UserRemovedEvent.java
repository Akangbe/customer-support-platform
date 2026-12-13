package com.supportplatform.user;

import java.util.UUID;

/**
 * Raised when someone is removed from a tenant for good. Listeners run in the
 * same transaction, so work is never left assigned to a person who is gone.
 */
public record UserRemovedEvent(UUID tenantId, UUID userId) {
}
