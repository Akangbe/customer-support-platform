package com.supportplatform.push;

import com.sun.net.httpserver.HttpServer;
import com.supportplatform.push.PushTransport.Result;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.json.JsonMapper;

import java.net.InetSocketAddress;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The parts of push that need neither Spring nor a database. */
class PushUnitTest {

    // ---- keys ----

    @Test
    void acceptsAMatchingKeyPair() {
        for (int i = 0; i < 20; i++) {
            PushTestKeys keys = PushTestKeys.generate();
            assertThat(VapidKeys.parse(keys.publicKey, keys.privateKey).publicKey()).isEqualTo(keys.publicKey);
        }
    }

    @Test
    void badKeysTurnPushOffAndAreNeverQuoted() {
        PushTestKeys one = PushTestKeys.generate();
        PushTestKeys other = PushTestKeys.generate();
        assertThatThrownBy(() -> VapidKeys.parse(one.publicKey, other.privateKey))
                .isInstanceOf(IllegalArgumentException.class).hasMessageNotContaining(other.privateKey);
        assertThat(transport(one.publicKey, other.privateKey).isEnabled()).isFalse();
        assertThat(transport("rubbish", "%%%").isEnabled()).isFalse();
        assertThat(transport(one.publicKey, "").isEnabled()).isFalse();
        assertThat(transport("", "").isEnabled()).isFalse();
        assertThat(transport("", "").publicKey()).isNull();
        assertThat(VapidKeys.parse(one.publicKey, one.privateKey).toString()).doesNotContain(one.privateKey);
    }

    // ---- addresses ----

    @ParameterizedTest
    @ValueSource(strings = {"https://fcm.googleapis.com/fcm/send/abc:def", "https://updates.push.services.mozilla.com/wpush/v2/x",
            "https://web.push.apple.com/QAbc", "https://wns2-by3p.notify.windows.com/w/?token=abc", "https://fcm.googleapis.com:443/x"})
    void acceptsTheRealPushServices(String endpoint) {
        assertThat(PushEndpointPolicy.allows(endpoint)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://fcm.googleapis.com/x", "https://localhost/x", "https://127.0.0.1:8081/x", "https://169.254.169.254/",
            "https://evil.com/fcm.googleapis.com", "https://fcm.googleapis.com.evil.com/x", "https://fcm.googleapis.com@evil.com/x",
            "https://evilpush.apple.com/x", "https://fcm.googleapis.com:8080/x", "https://user@fcm.googleapis.com/x",
            "file:///etc/passwd", "not a url", "https://storage.googleapis.com/x"})
    void refusesEverywhereElse(String endpoint) {
        assertThat(PushEndpointPolicy.allows(endpoint)).isFalse();
    }

    // ---- names ----

    @ParameterizedTest
    @CsvSource({"Tunde Adeyemi,Tunde", "'  Ada  ',Ada", "Chukwuemeka-Oluwaseun-Abiodun,Chukwuemeka-Oluwaseun-Ab…", "Ọlá Òkè,Ọlá",
            "08031234567,a customer", "+2348031234567,a customer", "ada@example.com,a customer", "https://x.co/a,a customer",
            "🌹,a customer", "'   ',a customer", "NIN12345678901,a customer"})
    void showsOnlyAFirstName(String whatsAppName, String shown) {
        assertThat(PushNotifier.firstName(whatsAppName)).isEqualTo(shown);
    }

    // ---- sending ----

    @ParameterizedTest
    @CsvSource({"201,DELIVERED", "200,DELIVERED", "404,GONE", "410,GONE", "429,RETRY", "500,RETRY", "503,RETRY",
            "400,REJECTED", "403,REJECTED", "413,REJECTED", "302,REJECTED"})
    void readsThePushServicesAnswer(int status, Result expected) throws Exception {
        AtomicReference<Map<String, String>> seen = new AtomicReference<>();
        AtomicReference<byte[]> body = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            var headers = exchange.getRequestHeaders();
            seen.set(Map.of("ttl", headers.getFirst("TTL"), "urgency", headers.getFirst("Urgency"),
                    "topic", headers.getFirst("Topic"), "authorization", headers.getFirst("Authorization"),
                    "encoding", headers.getFirst("Content-Encoding")));
            body.set(exchange.getRequestBody().readAllBytes());
            exchange.getResponseHeaders().add("Location", "http://127.0.0.1:1/elsewhere");
            exchange.sendResponseHeaders(status, -1);
            exchange.close();
        });
        server.start();
        try {
            PushTestKeys keys = PushTestKeys.generate();
            UUID chat = UUID.fromString("11111111-2222-3333-4444-555555555555");
            Result result = transport(keys.publicKey, keys.privateKey).send(
                    device("http://127.0.0.1:" + server.getAddress().getPort() + "/x"),
                    PushMessage.chat("New message from Tunde", "Nobody has taken this chat yet.", chat));

            assertThat(result).isEqualTo(expected);
            assertThat(seen.get()).containsEntry("ttl", "43200").containsEntry("urgency", "high")
                    .containsEntry("topic", "11111111222233334444555555555555").containsEntry("encoding", "aes128gcm");
            assertThat(seen.get().get("authorization")).startsWith("vapid t=").contains(keys.publicKey).doesNotContain(keys.privateKey);
            assertThat(new String(body.get())).doesNotContain("Tunde"); // encrypted for the device
        } finally {
            server.stop(0);
        }
    }

    @Test
    void anUnreachableServiceIsTriedAgainAndABrokenDeviceKeyIsNot() {
        PushTestKeys keys = PushTestKeys.generate();
        PushTransport transport = transport(keys.publicKey, keys.privateKey);
        assertThat(transport.send(device("http://127.0.0.1:1/x"), PushMessage.test())).isEqualTo(Result.RETRY);
        PushSubscription broken = device("http://127.0.0.1:1/x");
        ReflectionTestUtils.setField(broken, "p256dh", PushTestKeys.encode(new byte[65]));
        assertThat(transport.send(broken, PushMessage.test())).isEqualTo(Result.REJECTED);
    }

    @Test
    void thePayloadHoldsOnlyWhatTheScreenNeeds() {
        UUID chat = UUID.randomUUID();
        String payload = transport("", "").payload(PushMessage.chat("New message from Tunde", "Nobody has taken this chat yet.", chat));
        assertThat(JsonMapper.builder().build().readValue(payload, Map.class)).isEqualTo(Map.of(
                "title", "New message from Tunde", "body", "Nobody has taken this chat yet.",
                "tag", "chat-" + chat, "url", "/app/inbox/" + chat));
    }

    private static WebPushTransport transport(String publicKey, String privateKey) {
        return new WebPushTransport(publicKey, privateKey, "https://example.com", JsonMapper.builder().build());
    }

    private static PushSubscription device(String endpoint) {
        PushSubscription device = new PushSubscription();
        ReflectionTestUtils.setField(device, "id", UUID.randomUUID());
        ReflectionTestUtils.setField(device, "endpoint", endpoint);
        ReflectionTestUtils.setField(device, "p256dh", PushTestKeys.generate().publicKey);
        ReflectionTestUtils.setField(device, "auth", PushTestKeys.encode(new byte[16]));
        return device;
    }
}
