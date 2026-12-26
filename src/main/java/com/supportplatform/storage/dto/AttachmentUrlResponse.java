package com.supportplatform.storage.dto;

import java.time.Instant;

/**
 * Time-boxed URLs, not a byte proxy (storage-domain.md §7) — the backend hands these out and steps out of the way.
 * {@code url} shows the file; {@code downloadUrl} makes the browser save it under its own name.
 */
public record AttachmentUrlResponse(String url, String downloadUrl, Instant expiresAt) {
}
