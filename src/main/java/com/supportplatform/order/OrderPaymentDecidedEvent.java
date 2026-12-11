package com.supportplatform.order;

import java.util.UUID;

/**
 * Staff confirmed or rejected a payment screenshot. Published inside the
 * deciding transaction; the bot uses it to tell the customer.
 *
 * @param rejectReason the reason given, for a rejection only
 */
public record OrderPaymentDecidedEvent(UUID tenantId, UUID orderId, boolean confirmed, String rejectReason) {
}
