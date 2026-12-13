package com.supportplatform.push;

import com.zerodeplibs.webpush.httpclient.StandardHttpClientRequestPreparer;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Standard Web Push (RFC 8030, 8291, 8292): encrypts the text for the device
 * and posts it to the address its browser gave us.
 *
 * <p>Missing or broken keys turn push off and never stop the app from
 * starting: customer messages matter more than notifications about them.
 */
@Component
public class WebPushTransport implements PushTransport {

    private static final Logger log = LoggerFactory.getLogger(WebPushTransport.class);

    private final VapidKeys keys;
    private final String subject;
    private final ObjectMapper objectMapper;
    // Redirects are never followed: the endpoint's host was checked, a redirect's would not be.
    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public WebPushTransport(@Value("${app.push.vapid.public-key}") String publicKey,
                            @Value("${app.push.vapid.private-key}") String privateKey,
                            @Value("${app.push.vapid.subject}") String subject, ObjectMapper objectMapper) {
        this.keys = load(publicKey, privateKey);
        this.subject = subject;
        this.objectMapper = objectMapper;
    }

    private static VapidKeys load(String publicKey, String privateKey) {
        if (publicKey.isBlank() && privateKey.isBlank()) {
            log.info("Staff push notifications are off: no VAPID keys are set");
            return null;
        }
        try {
            VapidKeys keys = VapidKeys.parse(publicKey, privateKey);
            log.info("Staff push notifications are on");
            return keys;
        } catch (IllegalArgumentException e) {
            log.error("Staff push notifications are off: the VAPID keys cannot be used ({})", e.getMessage());
            return null;
        }
    }

    @Override
    public boolean isEnabled() {
        return keys != null;
    }

    @Override
    public String publicKey() {
        return keys == null ? null : keys.publicKey();
    }

    @Override
    public Result send(PushSubscription device, PushMessage message) {
        HttpRequest request;
        try {
            request = prepare(device, message);
        } catch (RuntimeException e) {
            log.warn("Could not build a push for device {}: {}", device.getId(), e.getClass().getSimpleName());
            return Result.REJECTED;
        }
        try {
            int status = http.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            if (status >= 200 && status < 300) {
                return Result.DELIVERED;
            }
            if (status == 404 || status == 410) {
                return Result.GONE;
            }
            log.warn("Push service answered {} for device {}", status, device.getId());
            return status == 429 || status >= 500 ? Result.RETRY : Result.REJECTED;
        } catch (IOException e) {
            log.warn("Push service unreachable for device {}: {}", device.getId(), e.getClass().getSimpleName());
            return Result.RETRY;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Result.REJECTED;
        }
    }

    private HttpRequest prepare(PushSubscription device, PushMessage message) {
        var target = new com.zerodeplibs.webpush.PushSubscription();
        target.setEndpoint(device.getEndpoint());
        var deviceKeys = new com.zerodeplibs.webpush.PushSubscription.Keys();
        deviceKeys.setP256dh(device.getP256dh());
        deviceKeys.setAuth(device.getAuth());
        target.setKeys(deviceKeys);
        return StandardHttpClientRequestPreparer.getBuilder()
                .pushSubscription(target)
                // Apple refuses a token valid for more than a day.
                .vapidJWTExpiresAfter(12, TimeUnit.HOURS)
                .vapidJWTSubject(subject)
                .pushMessage(payload(message))
                .ttl(message.ttl().toSeconds(), TimeUnit.SECONDS)
                .urgencyHigh()
                .topic(message.topic())
                .build(keys.pair())
                .toRequestBuilder()
                .timeout(Duration.ofSeconds(10))
                .build();
    }

    String payload(PushMessage message) {
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("title", message.title());
        payload.put("body", message.body());
        payload.put("tag", message.tag());
        payload.put("url", message.url());
        return objectMapper.writeValueAsString(payload);
    }

    @PreDestroy
    void close() {
        http.shutdownNow();
    }
}
