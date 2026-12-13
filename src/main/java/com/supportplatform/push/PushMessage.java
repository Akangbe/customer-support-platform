package com.supportplatform.push;

import java.time.Duration;
import java.util.UUID;

/**
 * What a notification says. It shows on a locked screen and passes through
 * Google, Apple, Mozilla or Microsoft (encrypted), so it names the customer by
 * first name and links to the chat. Never put message text, phone numbers or
 * form answers in it.
 *
 * @param tag notifications with the same tag replace each other on the device
 * @param url a path in this app, opened when the notification is tapped
 */
public record PushMessage(String title, String body, String tag, String url, Duration ttl) {

    private static final Duration WORK_DAY = Duration.ofHours(12);

    static PushMessage chat(String title, String body, UUID conversationId) {
        return new PushMessage(title, body, "chat-" + conversationId, "/app/inbox/" + conversationId, WORK_DAY);
    }

    static PushMessage order(String title, String body, UUID orderId) {
        return new PushMessage(title, body, "order-" + orderId, "/app/orders/" + orderId, WORK_DAY);
    }

    static PushMessage test() {
        return new PushMessage("Notifications are working", "This is a test from Relaydesk.", "test",
                "/app/settings/notifications", Duration.ofMinutes(5));
    }

    /** Lets the push service keep only the newest of a tag while a phone is off: at most 32 URL-safe characters. */
    String topic() {
        String compact = tag.substring(tag.indexOf('-') + 1).replace("-", "");
        return compact.length() <= 32 ? compact : compact.substring(0, 32);
    }
}
