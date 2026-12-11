package com.supportplatform.order;

import java.util.Optional;

public enum OrderStatus {
    AWAITING_PAYMENT,
    PAYMENT_TO_CHECK,
    PAID,
    IN_PROGRESS,
    SUBMITTED,
    DONE,
    CANCELLED;

    /** The one step staff may move an order forward by hand. Payment steps move only by confirming or rejecting. */
    public Optional<OrderStatus> manualNext() {
        return switch (this) {
            case PAID -> Optional.of(IN_PROGRESS);
            case IN_PROGRESS -> Optional.of(SUBMITTED);
            case SUBMITTED -> Optional.of(DONE);
            default -> Optional.empty();
        };
    }

    public boolean isClosed() {
        return this == DONE || this == CANCELLED;
    }
}
