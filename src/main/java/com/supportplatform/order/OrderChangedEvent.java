package com.supportplatform.order;

import java.util.UUID;

/** An order was created or changed; broadcast to the tenant's staff after commit. */
public record OrderChangedEvent(UUID tenantId, UUID orderId) {
}
