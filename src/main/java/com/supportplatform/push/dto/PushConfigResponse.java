package com.supportplatform.push.dto;

/** Whether this server can send notifications, and the key browsers need to subscribe. */
public record PushConfigResponse(boolean enabled, String publicKey) {
}
