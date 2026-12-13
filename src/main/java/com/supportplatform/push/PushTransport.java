package com.supportplatform.push;

/** Hands one notification to the push service behind a device. */
public interface PushTransport {

    enum Result {
        DELIVERED,
        /** The subscription no longer exists; never use it again. */
        GONE,
        /** Worth another try: the service was busy, broken or unreachable. */
        RETRY,
        /** Refused, and it would be refused again. */
        REJECTED
    }

    /** False when no signing keys are set, which turns the whole feature off. */
    boolean isEnabled();

    /** The key browsers subscribe with; null when off. */
    String publicKey();

    Result send(PushSubscription device, PushMessage message);
}
