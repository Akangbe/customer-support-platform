package com.supportplatform.push;

import com.supportplatform.push.PushTransport.Result;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Sends notifications on its own threads, so a slow or broken push service
 * never holds up customer messages, which every tenant shares one worker for.
 *
 * <p>The queue is in memory and bounded. A restart or a flood loses
 * notifications, never messages: the chat is still in the inbox.
 */
@Service
public class PushNotificationService {

    private static final Logger log = LoggerFactory.getLogger(PushNotificationService.class);

    private static final int THREADS = 4;
    private static final int MAX_WAITING = 2000;
    private static final int MAX_TRIES = 3;

    private final PushSubscriptionRepository subscriptions;
    private final PushTransport transport;
    private final long retryDelayMs;
    private final AtomicInteger waiting = new AtomicInteger();
    private final ScheduledThreadPoolExecutor executor = new ScheduledThreadPoolExecutor(THREADS,
            Thread.ofPlatform().name("push-", 0).daemon().factory());

    public PushNotificationService(PushSubscriptionRepository subscriptions, PushTransport transport,
                                   @Value("${app.push.retry-delay-ms:2000}") long retryDelayMs) {
        this.subscriptions = subscriptions;
        this.transport = transport;
        this.retryDelayMs = retryDelayMs;
    }

    public boolean isEnabled() {
        return transport.isEnabled();
    }

    /** Runs {@code work} on the push threads. Returns at once; does nothing when push is off. */
    void run(Runnable work) {
        if (transport.isEnabled()) {
            schedule(work, 0);
        }
    }

    /** Queues {@code message} for every device of these people. They must belong to {@code tenantId}. */
    void sendTo(UUID tenantId, Collection<UUID> userIds, PushMessage message) {
        if (!transport.isEnabled() || userIds.isEmpty()) {
            return;
        }
        List<PushSubscription> devices = subscriptions.findActive(tenantId, userIds);
        for (PushSubscription device : devices) {
            schedule(() -> attempt(device.getId(), device.getUserId(), message, 1), 0);
        }
    }

    private void attempt(UUID deviceId, UUID userId, PushMessage message, int tryNumber) {
        // Read again each time: the person may have signed out since it was queued.
        PushSubscription device = subscriptions.findByIdAndUserIdAndDisabledAtIsNull(deviceId, userId).orElse(null);
        if (device == null) {
            return;
        }
        Result result = transport.send(device, message);
        switch (result) {
            case DELIVERED -> subscriptions.markUsed(deviceId);
            case GONE -> subscriptions.disable(deviceId, device.getP256dh());
            case RETRY -> {
                if (tryNumber < MAX_TRIES) {
                    // 2 s, then 10 s.
                    long delay = tryNumber == 1 ? retryDelayMs : retryDelayMs * 5;
                    schedule(() -> attempt(deviceId, userId, message, tryNumber + 1), delay);
                } else {
                    log.warn("Gave up on a push to device {} after {} tries", deviceId, MAX_TRIES);
                }
            }
            case REJECTED -> { /* already logged by the transport */ }
        }
    }

    private void schedule(Runnable work, long delayMs) {
        if (waiting.incrementAndGet() > MAX_WAITING) {
            waiting.decrementAndGet();
            log.warn("Push queue is full; one notification dropped");
            return;
        }
        try {
            executor.schedule(() -> {
                try {
                    work.run();
                } catch (RuntimeException e) {
                    log.warn("Push notification failed: {}", e.toString());
                } finally {
                    waiting.decrementAndGet();
                }
            }, delayMs, TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException e) {
            waiting.decrementAndGet(); // shutting down
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
    }
}
