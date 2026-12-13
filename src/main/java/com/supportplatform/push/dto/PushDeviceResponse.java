package com.supportplatform.push.dto;

import com.supportplatform.push.PushSubscription;

import java.time.Instant;
import java.util.UUID;

/** A device in the person's own list. Leaves out the endpoint and keys. */
public record PushDeviceResponse(UUID id, String userAgent, Instant createdAt, Instant lastUsedAt) {

    public static PushDeviceResponse from(PushSubscription device) {
        return new PushDeviceResponse(device.getId(), device.getUserAgent(), device.getCreatedAt(), device.getLastUsedAt());
    }
}
