package com.supportplatform.push;

import com.supportplatform.push.dto.SubscribeRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;
import static org.springframework.http.HttpStatus.TOO_MANY_REQUESTS;

/** A person's own devices and choices. Nobody can see or change anyone else's. */
@Service
public class PushDeviceService {

    private static final Logger log = LoggerFactory.getLogger(PushDeviceService.class);

    private static final int MAX_DEVICES = 10;
    private static final int MAX_USER_AGENT = 300;
    private static final Duration TEST_EVERY = Duration.ofSeconds(5);

    private final PushSubscriptionRepository subscriptions;
    private final PushPreferenceRepository preferences;
    private final PushNotificationService push;
    private final Map<UUID, Instant> lastTest = new ConcurrentHashMap<>();

    public PushDeviceService(PushSubscriptionRepository subscriptions, PushPreferenceRepository preferences,
                             PushNotificationService push) {
        this.subscriptions = subscriptions;
        this.preferences = preferences;
        this.push = push;
    }

    @Transactional
    public PushSubscription subscribe(UUID tenantId, UUID userId, SubscribeRequest request) {
        if (!push.isEnabled()) {
            throw new ResponseStatusException(CONFLICT, "Notifications are not set up on this server yet");
        }
        if (!PushEndpointPolicy.allows(request.endpoint())) {
            log.warn("Refused a push subscription: its address is not a known push service");
            throw new ResponseStatusException(BAD_REQUEST, "This browser's notification service is not supported");
        }
        if (decodedLength(request.keys().p256dh()) != 65 || decodedLength(request.keys().auth()) != 16) {
            throw new ResponseStatusException(BAD_REQUEST, "The browser sent an invalid notification key");
        }
        String userAgent = request.userAgent();
        if (userAgent != null && userAgent.length() > MAX_USER_AGENT) {
            userAgent = userAgent.substring(0, MAX_USER_AGENT);
        }
        subscriptions.upsert(tenantId, userId, request.endpoint(), request.keys().p256dh(), request.keys().auth(), userAgent);
        PushSubscription saved = subscriptions.findByEndpoint(request.endpoint()).orElseThrow();
        subscriptions.prune(userId, MAX_DEVICES);
        return saved;
    }

    public void unsubscribe(UUID tenantId, UUID userId, String endpoint) {
        subscriptions.deleteOwnByEndpoint(tenantId, userId, endpoint);
    }

    public List<PushSubscription> devices(UUID tenantId, UUID userId) {
        return subscriptions.findActive(tenantId, List.of(userId));
    }

    public void remove(UUID tenantId, UUID userId, UUID deviceId) {
        if (subscriptions.deleteOwn(tenantId, userId, deviceId) == 0) {
            throw new ResponseStatusException(NOT_FOUND, "Device not found");
        }
    }

    public PushChoices choices(UUID userId) {
        return preferences.findById(userId).map(PushPreference::choices).orElse(PushChoices.ALL_ON);
    }

    public PushChoices choose(UUID tenantId, UUID userId, PushChoices choices) {
        preferences.save(tenantId, userId, choices);
        return choices;
    }

    /** Only ever to the caller's own devices. */
    public void sendTest(UUID tenantId, UUID userId) {
        if (devices(tenantId, userId).isEmpty()) {
            throw new ResponseStatusException(CONFLICT, "Turn on notifications on a device first");
        }
        Instant now = Instant.now();
        Instant previous = lastTest.put(userId, now);
        if (previous != null && previous.plus(TEST_EVERY).isAfter(now)) {
            throw new ResponseStatusException(TOO_MANY_REQUESTS, "Please wait a few seconds before sending another test");
        }
        push.sendTo(tenantId, List.of(userId), PushMessage.test());
    }

    private static int decodedLength(String base64Url) {
        try {
            return Base64.getUrlDecoder().decode(base64Url).length;
        } catch (IllegalArgumentException e) {
            return -1;
        }
    }
}
