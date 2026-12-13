package com.supportplatform.order.dto;

import com.supportplatform.order.FormStatus;
import com.supportplatform.order.OrderFileKind;
import com.supportplatform.order.OrderStatus;
import com.supportplatform.order.PaymentStatus;
import com.supportplatform.order.ServiceCode;

import java.net.URI;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** One order with everything staff need to work it. URLs are short-lived presigned links. */
public record OrderDetailResponse(
        UUID id,
        String ref,
        UUID customerId,
        String customerName,
        String customerPhone,
        UUID conversationId,
        ServiceCode service,
        String option,
        boolean isMedical,
        long priceKobo,
        OrderStatus status,
        UUID assignedUserId,
        String assignedUserName,
        Instant createdAt,
        Instant updatedAt,
        List<Field> fields,
        List<File> files,
        List<Payment> payments,
        FormStatus formStatus
) {
    /** {@code secret}: the answer is kept but {@code value} is empty; an Owner or Admin asks for it separately. */
    public record Field(String key, String label, String section, String value, boolean secret) {
    }

    public record File(UUID id, OrderFileKind kind, String fileName, String mime, long sizeBytes, URI downloadUrl) {
    }

    public record Payment(UUID id, PaymentStatus status, URI screenshotUrl, Instant submittedAt, String reviewedByName,
                          Instant reviewedAt, String rejectReason) {
    }
}
