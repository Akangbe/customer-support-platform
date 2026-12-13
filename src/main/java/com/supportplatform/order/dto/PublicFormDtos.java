package com.supportplatform.order.dto;

import com.supportplatform.order.OrderFileKind;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The public order form's request and response shapes (frontend src/types/nerd-form.ts). */
public final class PublicFormDtos {

    private PublicFormDtos() {
    }

    public enum TokenStatus { OPEN, USED, EXPIRED }

    /** {@code fields}: what to ask, or null for the NERD form, whose fields the form page has itself. */
    public record FormInfo(TokenStatus status, String tenantName, String orderRef, String serviceLabel, long priceKobo,
                           Instant expiresAt, long maxFileSizeBytes, List<Field> fields) {
    }

    /** One question. {@code type} is a lower-case {@code NerdFormDefinition.Type}. */
    public record Field(String key, String label, String section, String type, List<String> options, String defaultValue) {
    }

    public record UploadedFile(UUID id, OrderFileKind kind, String fileName, long sizeBytes) {
    }

    /** {@code files}: the uploaded file id for each document. */
    public record Submit(Map<String, String> fields, Map<OrderFileKind, String> files, Boolean consent) {

        /** Without the answers: they can hold a password or a NIN, and must never reach a log line. */
        @Override
        public String toString() {
            return "Submit[answers hidden]";
        }
    }
}
