package com.supportplatform.storage;

import java.net.URI;
import java.time.Duration;

/**
 * The boundary interface (storage-domain.md §3, Rule 4's pattern
 * applied to object storage) — {@link R2StorageGateway} is the only
 * class permitted to import an AWS SDK/S3 shape.
 */
public interface StorageGateway {

    void upload(String objectKey, byte[] content, String contentType);

    /** Copies inside the bucket, without the bytes passing through this app. */
    void copy(String fromObjectKey, String toObjectKey);

    byte[] download(String objectKey);

    URI generatePresignedGetUrl(String objectKey, Duration ttl);

    /** Like {@link #generatePresignedGetUrl}, but the browser saves the file under {@code fileName} instead of showing it. */
    URI generatePresignedDownloadUrl(String objectKey, String fileName, Duration ttl);
}
