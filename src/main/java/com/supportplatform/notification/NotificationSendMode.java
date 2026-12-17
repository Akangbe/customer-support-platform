package com.supportplatform.notification;

/**
 * How a notification actually went out (V29).
 *
 * <p>{@link #TEXT} only when the caller supplied {@code text} AND the
 * recipient had messaged the tenant's number inside the 24-hour customer
 * service window; otherwise the approved template, as before.
 */
public enum NotificationSendMode {
    TEMPLATE,
    TEXT
}
