package com.supportplatform.order.dto;

import com.supportplatform.order.OrderStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.UUID;

/** Bodies of the order action endpoints. */
public final class OrderActionRequests {

    private OrderActionRequests() {
    }

    public record Reason(@NotBlank @Size(min = 3, max = 300) String reason) {
    }

    /** {@code userId} null unassigns. */
    public record Assign(UUID userId) {
    }

    public record ChangeStatus(@NotNull OrderStatus status) {
    }
}
