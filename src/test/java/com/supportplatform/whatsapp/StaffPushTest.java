package com.supportplatform.whatsapp;

import com.supportplatform.message.MessageRepository;
import com.supportplatform.order.OrderService;
import com.supportplatform.push.PushMessage;
import com.supportplatform.push.PushSubscription;
import com.supportplatform.push.PushTestKeys;
import com.supportplatform.push.PushTransport;
import com.supportplatform.push.PushTransport.Result;
import com.supportplatform.user.UserRole;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BiFunction;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Staff notifications from the real WhatsApp webhook to the point where a push
 * would leave the server: who is told, what it says, and that nothing about
 * it can slow down or break message handling. WhatsApp and the push services
 * are both stand-ins, so nothing leaves the machine.
 */
@TestPropertySource(properties = "app.push.retry-delay-ms=20")
class StaffPushTest extends AbstractWhatsAppIntegrationTest {

    private static final String CUSTOMER = "2348031239999";

    private record Sent(UUID tenantId, UUID userId, PushMessage message) {
    }

    private record Team(UUID tenantId, String phoneId, MockHttpSession owner, UUID ownerId, MockHttpSession agent, UUID agentId) {
    }

    @MockitoBean
    private WhatsAppGateway gateway;
    @MockitoBean
    private PushTransport transport;
    @Autowired
    private InboundEventProcessor inboundEventProcessor;
    @Autowired
    private OutboundMessageSender outboundMessageSender;
    @Autowired
    private MessageRepository messageRepository;
    @Autowired
    private OrderService orderService;
    @Autowired
    private JdbcTemplate jdbc;

    private final List<Sent> sent = new CopyOnWriteArrayList<>();
    private volatile BiFunction<PushSubscription, PushMessage, Result> answer = (device, message) -> Result.DELIVERED;

    @BeforeEach
    void standIns() {
        when(gateway.sendText(any(), anyString(), anyString())).thenReturn(SendResult.success("wamid.pushT"));
        when(gateway.sendButtons(any(), anyString(), anyString(), anyList())).thenReturn(SendResult.success("wamid.B"));
        when(gateway.sendList(any(), anyString(), anyString(), any())).thenReturn(SendResult.success("wamid.L"));
        when(transport.isEnabled()).thenReturn(true);
        when(transport.publicKey()).thenReturn("test-public-key");
        when(transport.send(any(), any())).thenAnswer(call -> {
            PushSubscription device = call.getArgument(0);
            PushMessage message = call.getArgument(1);
            sent.add(new Sent(device.getTenantId(), device.getUserId(), message));
            return answer.apply(device, message);
        });
    }

    /** Bot replies left unsent would crowd out other test classes' messages. */
    @AfterEach
    void sendLeftovers() {
        outboundMessageSender.sendPending();
    }

    @Test
    void anUnassignedChatTellsTheWholeTeamAndNobodyElse() throws Exception {
        Team team = team("1");
        Team other = team("1b");

        receive(text(team.phoneId, "wamid.pushP1", "My NIN is 12345678901, please help"));

        awaitSent(2);
        settle();
        assertThat(sent).extracting(Sent::userId).containsExactlyInAnyOrder(team.ownerId, team.agentId);
        assertThat(sent).extracting(Sent::tenantId).containsOnly(team.tenantId).doesNotContain(other.tenantId);
        PushMessage message = sent.getFirst().message();
        assertThat(message.title()).isEqualTo("New message from Tunde");
        assertThat(message.url()).isEqualTo("/app/inbox/" + conversationId(team));
        // Nothing the customer wrote, nor their number or surname, may be in it.
        assertThat(message.toString()).doesNotContain("12345678901").doesNotContain("NIN").doesNotContain(CUSTOMER)
                .doesNotContain("Adeyemi").doesNotContain("please help");
    }

    @Test
    void anAssignedChatTellsOnlyItsAgent() throws Exception {
        Team team = team("2");
        receive(text(team.phoneId, "wamid.pushQ1", "Hello"));
        awaitSent(2);
        sent.clear();

        assign(team.owner, conversationId(team), team.agentId).andExpect(status().isOk());
        awaitSent(1);
        assertThat(sent.getFirst().userId()).isEqualTo(team.agentId);
        assertThat(sent.getFirst().message().title()).isEqualTo("A chat was assigned to you");
        String chatTag = sent.getFirst().message().tag();
        sent.clear();

        receive(text(team.phoneId, "wamid.pushQ2", "Are you there?"));
        awaitSent(1);
        settle();
        assertThat(sent).extracting(Sent::userId).containsExactly(team.agentId);
        // Same tag, so on the phone the second replaces the first.
        assertThat(sent.getFirst().message().tag()).isEqualTo(chatTag);
    }

    @Test
    void takingAChatYourselfOrReplyingNotifiesNobody() throws Exception {
        Team team = team("3");
        receive(text(team.phoneId, "wamid.pushR1", "Hello"));
        awaitSent(2);
        sent.clear();

        assign(team.agent, conversationId(team), team.agentId).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/conversations/" + conversationId(team) + "/messages").session(team.agent)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"body\":\"Hi, how can I help?\"}"))
                .andExpect(status().is2xxSuccessful());
        settle();

        assertThat(sent).isEmpty();
    }

    @Test
    void theBotKeepsStaffQuietUntilItNeedsAPersonThenTellsThemOnce() throws Exception {
        Team team = team("4");
        botOn(team);

        receive(text(team.phoneId, "wamid.pushS1", "Hi"));
        receive(buttonReply(team.phoneId, "wamid.pushS2", "line_nysc", "NYSC services"));
        settle();
        assertThat(sent).isEmpty();

        receive(buttonReply(team.phoneId, "wamid.pushS3", "agent", "Talk to a person"));
        awaitSent(2);
        settle();
        assertThat(sent).hasSize(2);
        assertThat(sent).extracting(s -> s.message().title()).containsOnly("A chat needs a person");
        sent.clear();

        receive(text(team.phoneId, "wamid.pushS4", "Hello?"));
        awaitSent(2);
        assertThat(sent).extracting(s -> s.message().title()).containsOnly("New message from Tunde");
        settle();
        sent.clear();

        // The greeting brought the bot back. Its buttons are not for staff, but what the customer types still is.
        receive(buttonReply(team.phoneId, "wamid.pushS5", "line_nysc", "NYSC services"));
        settle();
        assertThat(sent).isEmpty();
        receive(text(team.phoneId, "wamid.pushS6", "I still need to speak to someone"));
        awaitSent(2);
    }

    @Test
    void someoneWhoTurnedOffHandOffsStillHearsTheMessageThatCausedOne() throws Exception {
        Team team = team("5");
        botOn(team);
        choose(team.agent, true, true, true, false, true);
        receive(text(team.phoneId, "wamid.pushT1", "Hi"));
        receive(buttonReply(team.phoneId, "wamid.pushT2", "agent", "Talk to a person"));

        awaitSent(2);
        settle();
        assertThat(sent).filteredOn(s -> s.userId().equals(team.ownerId)).extracting(s -> s.message().title())
                .containsExactly("A chat needs a person");
        assertThat(sent).filteredOn(s -> s.userId().equals(team.agentId)).extracting(s -> s.message().title())
                .containsExactly("New message from Tunde");
    }

    @Test
    void aPaymentScreenshotAsksForACheckButTheSimulatorsDoesNot() throws Exception {
        Team team = team("6");
        botOn(team);
        receive(text(team.phoneId, "wamid.pushU1", "Hi"));
        UUID customerId = jdbc.queryForObject("SELECT id FROM customer WHERE tenant_id = ?", UUID.class, team.tenantId);
        UUID orderId = orderAwaitingPayment(team, customerId);

        orderService.recordPayment(team.tenantId, orderId, attachment(team));
        awaitSent(2);
        assertThat(sent.getFirst().message().title()).isEqualTo("Payment screenshot to check");
        assertThat(sent.getFirst().message().body()).isEqualTo("RR-10042, from Tunde.");
        assertThat(sent.getFirst().message().url()).isEqualTo("/app/orders/" + orderId);
        settle();
        sent.clear();

        // The same thing from the simulator's pretend customer is practice, not work.
        jdbc.update("UPDATE customer SET phone = '+999000000001' WHERE id = ?", customerId);
        orderService.recordPayment(team.tenantId, orderId, attachment(team));
        settle();
        assertThat(sent).isEmpty();
    }

    @Test
    void everySwitchIsObeyed() throws Exception {
        Team team = team("7");
        mockMvc.perform(get("/api/v1/push/preferences").session(team.agent)).andExpect(status().isOk())
                .andExpect(jsonPath("$.unassignedMessages").value(true)).andExpect(jsonPath("$.paymentReceived").value(true));
        choose(team.agent, false, false, false, true, true);
        choose(team.agent, false, false, false, true, true); // saving twice is fine

        receive(text(team.phoneId, "wamid.pushV1", "Hello"));
        awaitSent(1);
        assign(team.owner, conversationId(team), team.agentId).andExpect(status().isOk());
        receive(text(team.phoneId, "wamid.pushV2", "Hello again"));
        settle();

        assertThat(sent).extracting(Sent::userId).containsExactly(team.ownerId);
        mockMvc.perform(patch("/api/v1/push/preferences").session(team.agent).contentType(MediaType.APPLICATION_JSON)
                .content("{\"botHandoff\":true}")).andExpect(status().isBadRequest());
    }

    @Test
    void aSlowPushServiceNeverHoldsUpMessagesOrTheWebhook() throws Exception {
        Team team = team("8");
        CountDownLatch release = new CountDownLatch(1);
        answer = (device, message) -> {
            try {
                release.await(60, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return Result.DELIVERED;
        };
        try {
            Instant start = Instant.now();
            for (int i = 0; i < 10; i++) {
                receive(text(team.phoneId, "wamid.pushW" + i, "Message " + i));
            }
            assertThat(Duration.between(start, Instant.now())).isLessThan(Duration.ofSeconds(15));
            for (int i = 0; i < 10; i++) {
                assertThat(messageRepository.findByTenantIdAndWaMessageId(team.tenantId, "wamid.pushW" + i)).isPresent();
            }
            assertThat(sent.size()).isLessThanOrEqualTo(4); // every push thread is stuck, and nothing else is
        } finally {
            release.countDown();
        }
        awaitSent(20);
    }

    @Test
    void aBrokenPushNeverLosesAMessage() throws Exception {
        Team team = team("9");
        answer = (device, message) -> {
            throw new IllegalStateException("boom");
        };
        receive(text(team.phoneId, "wamid.pushX1", "Hello"));
        awaitSent(2);
        assertThat(messageRepository.findByTenantIdAndWaMessageId(team.tenantId, "wamid.pushX1")).isPresent();
        assertThat(jdbc.queryForObject("SELECT status FROM webhook_event WHERE payload LIKE '%wamid.pushX1%'", String.class))
                .isEqualTo("PROCESSED");
    }

    @Test
    void aDeadDeviceIsTurnedOffAndABusyServiceIsTriedThreeTimes() throws Exception {
        Team team = team("10");
        answer = (device, message) -> device.getUserId().equals(team.agentId) ? Result.GONE : Result.RETRY;

        receive(text(team.phoneId, "wamid.pushY1", "Hello"));
        awaitSent(4); // once to the dead device, three times to the busy one
        settle();

        assertThat(sent).filteredOn(s -> s.userId().equals(team.agentId)).hasSize(1);
        assertThat(sent).filteredOn(s -> s.userId().equals(team.ownerId)).hasSize(3);
        assertDevices(team.agent, 0);
        assertDevices(team.owner, 1);

        // Turning it on again on the same device revives it.
        subscribe(team.agent, endpoint("10-agent")).andExpect(status().isOk());
        assertDevices(team.agent, 1);
    }

    @Test
    void devicesBelongToOnePersonAndCanBeRemoved() throws Exception {
        Team team = team("11");
        Team other = team("11b");
        String ownersDevice = deviceId(team.owner);

        // Neither a colleague nor another tenant can remove it, by id or by address.
        for (MockHttpSession stranger : List.of(team.agent, other.owner)) {
            mockMvc.perform(post("/api/v1/push/devices/" + ownersDevice + "/remove").session(stranger)).andExpect(status().isNotFound());
            unsubscribe(stranger, endpoint("11-owner")).andExpect(status().isNoContent());
        }
        mockMvc.perform(get("/api/v1/push/devices").session(team.owner)).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].userAgent").value("Test browser"))
                .andExpect(jsonPath("$[0].endpoint").doesNotExist()).andExpect(jsonPath("$[0].auth").doesNotExist());

        // Someone else signs in on the same browser: it becomes theirs, whole.
        subscribe(other.agent, endpoint("11-owner")).andExpect(status().isOk());
        assertDevices(team.owner, 0);
        receive(text(team.phoneId, "wamid.pushZ1", "Hello"));
        awaitSent(1);
        settle();
        assertThat(sent).extracting(Sent::userId).containsExactly(team.agentId);

        mockMvc.perform(post("/api/v1/push/devices/" + deviceId(team.agent) + "/remove").session(team.agent)).andExpect(status().isNoContent());
        assertDevices(team.agent, 0);
        unsubscribe(other.owner, endpoint("11b-owner")).andExpect(status().isNoContent());
        assertDevices(other.owner, 0);
    }

    @Test
    void aTestGoesOnlyToTheCallersOwnDevices() throws Exception {
        Team team = team("12");
        mockMvc.perform(post("/api/v1/push/test").session(team.agent)).andExpect(status().isAccepted());
        awaitSent(1);
        mockMvc.perform(post("/api/v1/push/test").session(team.agent)).andExpect(status().isTooManyRequests());
        settle();
        assertThat(sent).extracting(Sent::userId).containsExactly(team.agentId);

        unsubscribe(team.owner, endpoint("12-owner"));
        mockMvc.perform(post("/api/v1/push/test").session(team.owner)).andExpect(status().isConflict());
    }

    @Test
    void disablingSomeoneSilencesTheirDevicesAtOnce() throws Exception {
        Team team = team("13");
        mockMvc.perform(post("/api/v1/users/" + team.agentId + "/disable").session(team.owner)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM push_subscription WHERE user_id = ?", Long.class, team.agentId)).isZero();

        receive(text(team.phoneId, "wamid.pushAA1", "Hello"));
        awaitSent(1);
        settle();
        assertThat(sent).extracting(Sent::userId).containsExactly(team.ownerId);
    }

    @Test
    void removingSomeoneForGoodSilencesTheirDevicesAndTellsTheTeamInstead() throws Exception {
        Team team = team("17");
        receive(text(team.phoneId, "wamid.pushDD1", "Hello"));
        awaitSent(2);
        assign(team.owner, conversationId(team), team.agentId).andExpect(status().isOk());
        awaitSent(3);
        settle();
        sent.clear();

        mockMvc.perform(post("/api/v1/users/" + team.agentId + "/remove").session(team.owner)).andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM push_subscription WHERE user_id = ?", Long.class, team.agentId)).isZero();

        // Their chat went back to unassigned, so the rest of the team hears about it.
        receive(text(team.phoneId, "wamid.pushDD2", "Anyone there?"));
        awaitSent(1);
        settle();
        assertThat(sent).extracting(Sent::userId).containsExactly(team.ownerId);
    }

    @Test
    void refusesStrangersClientsAndUnknownAddresses() throws Exception {
        Team team = team("14");
        mockMvc.perform(get("/api/v1/push/config")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/push/config").session(team.owner)).andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.publicKey").value("test-public-key"));
        for (String bad : List.of("https://127.0.0.1:8081/actuator", "http://fcm.googleapis.com/x", "https://evil.example/x")) {
            subscribe(team.owner, bad).andExpect(status().isBadRequest());
        }
        subscribe(team.owner, endpoint("x"), "short", "short").andExpect(status().isBadRequest());

        // A client business's login is not staff.
        UUID clientAccount = UUID.randomUUID();
        jdbc.update("INSERT INTO client_account (id, tenant_id, name) VALUES (?, ?, 'Client Co')", clientAccount, team.tenantId);
        jdbc.update("UPDATE app_user SET role = 'CLIENT', client_account_id = ? WHERE id = ?", clientAccount, team.agentId);
        MockHttpSession client = login("agent-push14@ritarock.test");
        mockMvc.perform(get("/api/v1/push/config").session(client)).andExpect(status().isForbidden());
        subscribe(client, endpoint("14-client")).andExpect(status().isForbidden());
        // Even a device left over from when they were staff hears nothing.
        receive(text(team.phoneId, "wamid.pushBB1", "Hello"));
        awaitSent(1);
        settle();
        assertThat(sent).extracting(Sent::userId).containsExactly(team.ownerId);
    }

    @Test
    void withoutKeysTheFeatureIsSimplyOff() throws Exception {
        Team team = team("15");
        when(transport.isEnabled()).thenReturn(false);
        receive(text(team.phoneId, "wamid.pushCC1", "Hello"));
        settle();
        assertThat(sent).isEmpty();
        subscribe(team.owner, endpoint("15-new")).andExpect(status().isConflict());
        assertThat(messageRepository.findByTenantIdAndWaMessageId(team.tenantId, "wamid.pushCC1")).isPresent();
    }

    @Test
    void keepsTheNewestTenDevices() throws Exception {
        Team team = team("16");
        for (int i = 0; i < 12; i++) {
            subscribe(team.owner, endpoint("16-" + i)).andExpect(status().isOk());
        }
        assertDevices(team.owner, 10);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM push_subscription WHERE endpoint = ?", Long.class, endpoint("16-11"))).isOne();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM push_subscription WHERE endpoint = ?", Long.class, endpoint("16-0"))).isZero();
    }

    // ---- helpers ----

    /** A workspace with WhatsApp connected and an owner and an agent, each with one device. */
    private Team team(String n) throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Push Co " + n, "Owner " + n, "owner-push" + n + "@ritarock.test", "password123");
        MockHttpSession agent = inviteActivateAndLogin(owner, "agent-push" + n + "@ritarock.test", "Agent " + n, UserRole.AGENT, "password123");
        connectWhatsApp(owner, "push-pn-" + n);
        subscribe(owner, endpoint(n + "-owner")).andExpect(status().isOk());
        subscribe(agent, endpoint(n + "-agent")).andExpect(status().isOk());
        return new Team(extractTenantId(owner), "push-pn-" + n, owner, UUID.fromString(extractUserId(owner)),
                agent, UUID.fromString(extractUserId(agent)));
    }

    private void botOn(Team team) {
        jdbc.update("UPDATE tenant SET bot_enabled = TRUE WHERE id = ?", team.tenantId);
    }

    private static String endpoint(String name) {
        return "https://fcm.googleapis.com/fcm/send/" + name;
    }

    private ResultActions subscribe(MockHttpSession who, String endpoint) throws Exception {
        return subscribe(who, endpoint, PushTestKeys.generate().publicKey, PushTestKeys.encode(new byte[16]));
    }

    private ResultActions subscribe(MockHttpSession who, String endpoint, String p256dh, String auth) throws Exception {
        return mockMvc.perform(post("/api/v1/push/subscribe").session(who).contentType(MediaType.APPLICATION_JSON).content("""
                {"endpoint":"%s","expirationTime":null,"keys":{"p256dh":"%s","auth":"%s"},"userAgent":"Test browser"}
                """.formatted(endpoint, p256dh, auth)));
    }

    private ResultActions unsubscribe(MockHttpSession who, String endpoint) throws Exception {
        return mockMvc.perform(post("/api/v1/push/unsubscribe").session(who).contentType(MediaType.APPLICATION_JSON)
                .content("{\"endpoint\":\"" + endpoint + "\"}"));
    }

    private void assertDevices(MockHttpSession who, int count) throws Exception {
        mockMvc.perform(get("/api/v1/push/devices").session(who)).andExpect(jsonPath("$", hasSize(count)));
    }

    private String deviceId(MockHttpSession who) throws Exception {
        return objectMapper.readTree(mockMvc.perform(get("/api/v1/push/devices").session(who)).andReturn()
                .getResponse().getContentAsString()).get(0).get("id").asText();
    }

    private void choose(MockHttpSession who, boolean mine, boolean unassigned, boolean assigned, boolean handoff, boolean payment) throws Exception {
        mockMvc.perform(patch("/api/v1/push/preferences").session(who).contentType(MediaType.APPLICATION_JSON).content("""
                {"assignedMessages":%s,"unassignedMessages":%s,"chatAssigned":%s,"botHandoff":%s,"paymentReceived":%s}
                """.formatted(mine, unassigned, assigned, handoff, payment))).andExpect(status().isOk());
    }

    private ResultActions assign(MockHttpSession who, UUID conversationId, UUID agentId) throws Exception {
        return mockMvc.perform(post("/api/v1/conversations/" + conversationId + "/assign").session(who)
                .contentType(MediaType.APPLICATION_JSON).content("{\"agentId\":\"" + agentId + "\"}"));
    }

    private MockHttpSession login(String email) throws Exception {
        return (MockHttpSession) mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"password123\"}"))
                .andExpect(status().isOk()).andReturn().getRequest().getSession();
    }

    private UUID conversationId(Team team) {
        return jdbc.queryForObject("SELECT id FROM conversation WHERE tenant_id = ?", UUID.class, team.tenantId);
    }

    private UUID orderAwaitingPayment(Team team, UUID customerId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO orders (id, tenant_id, ref, customer_id, conversation_id, service, is_medical, price_kobo, status, created_at, updated_at)
                VALUES (?, ?, 'RR-10042', ?, ?, 'DIRECT_POSTING', FALSE, 100, 'AWAITING_PAYMENT', now(), now())
                """, id, team.tenantId, customerId, conversationId(team));
        return id;
    }

    private UUID attachment(Team team) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO attachment (id, tenant_id, object_key, file_name, content_type, size_bytes, created_at) "
                + "VALUES (?, ?, ?, 'p.jpg', 'image/jpeg', 10, now())", id, team.tenantId, "k/" + id);
        return id;
    }

    private void awaitSent(int count) {
        Awaitility.await().atMost(Duration.ofSeconds(10)).until(() -> sent.size() >= count);
    }

    /** Long enough for anything wrongly queued to have been sent: the stand-in answers at once. */
    private static void settle() throws InterruptedException {
        Thread.sleep(500);
    }

    private void receive(String payload) throws Exception {
        postSignedWebhook(payload);
        inboundEventProcessor.processPending();
    }

    private static String envelope(String phoneNumberId, String message) {
        return """
                {"object":"whatsapp_business_account","entry":[{"id":"waba-push","changes":[{"field":"messages","value":{
                  "messaging_product":"whatsapp",
                  "metadata":{"display_phone_number":"2348000000000","phone_number_id":"%s"},
                  "contacts":[{"profile":{"name":"Tunde Adeyemi"},"wa_id":"%s"}],
                  "messages":[%s]}}]}]}
                """.formatted(phoneNumberId, CUSTOMER, message);
    }

    private static String text(String phoneNumberId, String id, String body) {
        return envelope(phoneNumberId, """
                {"from":"%s","id":"%s","timestamp":"1765440000","type":"text","text":{"body":"%s"}}
                """.formatted(CUSTOMER, id, body));
    }

    private static String buttonReply(String phoneNumberId, String id, String replyId, String title) {
        return envelope(phoneNumberId, """
                {"context":{"from":"2348000000000","id":"wamid.PREV"},"from":"%s","id":"%s","timestamp":"1765440001",
                 "type":"interactive","interactive":{"type":"button_reply","button_reply":{"id":"%s","title":"%s"}}}
                """.formatted(CUSTOMER, id, replyId, title));
    }
}
