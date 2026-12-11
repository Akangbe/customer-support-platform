package com.supportplatform.order.dto;

import com.supportplatform.order.OrderFileKind;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/** The public NERD form's request and response shapes (frontend src/types/nerd-form.ts). */
public final class PublicFormDtos {

    private PublicFormDtos() {
    }

    public enum TokenStatus { OPEN, USED, EXPIRED }

    public record FormInfo(TokenStatus status, String tenantName, String orderRef, String serviceLabel, long priceKobo,
                           Instant expiresAt, long maxFileSizeBytes) {
    }

    public record UploadedFile(UUID id, OrderFileKind kind, String fileName, long sizeBytes) {
    }

    /** {@code files}: the uploaded file id for each document. */
    public record Submit(Map<String, String> fields, Map<OrderFileKind, String> files, Boolean consent) {
    }
}
