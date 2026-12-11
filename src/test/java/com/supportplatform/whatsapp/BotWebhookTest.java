package com.supportplatform.whatsapp;

import com.supportplatform.message.InteractiveContent;
import com.supportplatform.message.Message;
import com.supportplatform.message.MessageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The bot on the real WhatsApp path: Meta's webhook JSON in (button and
 * list replies exactly as Meta sends them), interactive messages out
 * through the gateway, which is mocked so nothing reaches Meta.
 */
class BotWebhookTest extends AbstractWhatsAppIntegrationTest {

    @MockitoBean
    private WhatsAppGateway gateway;

    @Autowired
    private InboundEventProcessor inboundEventProcessor;
    @Autowired
    private OutboundMessageSender outboundMessageSender;
    @Autowired
    private MessageRepository messageRepository;
    @Autowired
    private JdbcTemplate jdbc;

    /**
     * Every send succeeds. An unstubbed mock returns null, which leaves the
     * message PENDING forever; the sender takes the oldest 20 pending
     * messages, so leftovers would crowd out other test classes' messages.
     */
    @BeforeEach
    void everySendSucceeds() {
        when(gateway.sendText(any(), anyString(), anyString())).thenReturn(SendResult.success("wamid.T"));
        when(gateway.sendButtons(any(), anyString(), anyString(), anyList())).thenReturn(SendResult.success("wamid.B"));
        when(gateway.sendList(any(), anyString(), anyString(), any())).thenReturn(SendResult.success("wamid.L"));
    }

    @Test
    void buttonAndListRepliesFromMetaDriveTheBot() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Webhook Bot 1", "Owner WB1", "owner-wb1@ritarock.test", "password123");
        UUID tenantId = extractTenantId(owner);
        String phoneNumberId = connectWhatsApp(owner, "bot-pn-1001");
        addPrice(owner, "DIRECT_POSTING", "Lagos or Abuja", 15_000_000);
        jdbc.update("UPDATE tenant SET bot_enabled = TRUE WHERE id = ?", tenantId);
        receive(text(phoneNumberId, "wamid.W1", "Hi"));
        outboundMessageSender.sendPending();

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<InteractiveContent.Button>> buttons = ArgumentCaptor.forClass(List.class);
        verify(gateway, timeout(5000)).sendButtons(any(), eq("+2348031230001"), anyString(), buttons.capture());
        assertThat(buttons.getValue()).extracting(InteractiveContent.Button::id).containsExactly("line_nysc", "line_nerd", "agent");

        receive(buttonReply(phoneNumberId, "wamid.W2", "line_nysc", "NYSC services"));
        outboundMessageSender.sendPending();
        ArgumentCaptor<InteractiveContent.ListMessage> list = ArgumentCaptor.forClass(InteractiveContent.ListMessage.class);
        verify(gateway, timeout(5000)).sendList(any(), eq("+2348031230001"), anyString(), list.capture());
        assertThat(list.getValue().sections().getFirst().rows()).extracting(InteractiveContent.Row::id)
                .contains("svc_DIRECT_POSTING", "svc_INCAMP_PPA_POSTING");

        receive(listReply(phoneNumberId, "wamid.W3", "svc_DIRECT_POSTING", "Direct posting"));
        outboundMessageSender.sendPending();
        // The location question goes out once the tap is handled: a sign the bot moved on.
        verify(gateway, timeout(5000)).sendButtons(any(), eq("+2348031230001"), org.mockito.ArgumentMatchers.contains("where"), anyList());

        Message tap = messageRepository.findByTenantIdAndWaMessageId(tenantId, "wamid.W2").orElseThrow();
        assertThat(tap.getReplyId()).isEqualTo("line_nysc");
        assertThat(tap.getBody()).isEqualTo("NYSC services");
        Message row = messageRepository.findByTenantIdAndWaMessageId(tenantId, "wamid.W3").orElseThrow();
        assertThat(row.getReplyId()).isEqualTo("svc_DIRECT_POSTING");
        assertThat(jdbc.queryForObject("SELECT step FROM bot_session WHERE tenant_id = ?", String.class, tenantId))
                .isEqualTo("NYSC_LOCATION");
    }

    @Test
    void theBotSaysNothingWhileItIsSwitchedOff() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Webhook Bot 2", "Owner WB2", "owner-wb2@ritarock.test", "password123");
        UUID tenantId = extractTenantId(owner);
        String phoneNumberId = connectWhatsApp(owner, "bot-pn-1002");

        receive(text(phoneNumberId, "wamid.X1", "Hi"));

        assertThat(messageRepository.findByTenantIdAndWaMessageId(tenantId, "wamid.X1")).isPresent();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bot_session WHERE tenant_id = ?", Long.class, tenantId)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM message WHERE tenant_id = ? AND direction = 'OUTBOUND'", Long.class, tenantId)).isZero();
        verify(gateway, never()).sendButtons(any(), anyString(), anyString(), anyList());
    }

    @Test
    void aBotFaultNeverLosesTheCustomersMessage() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Webhook Bot 3", "Owner WB3", "owner-wb3@ritarock.test", "password123");
        UUID tenantId = extractTenantId(owner);
        String phoneNumberId = connectWhatsApp(owner, "bot-pn-1003");
        jdbc.update("UPDATE tenant SET bot_enabled = TRUE WHERE id = ?", tenantId);
        // A broken session row: its data is not JSON, so the bot throws.
        receive(text(phoneNumberId, "wamid.Y0", "Hi"));
        jdbc.update("UPDATE bot_session SET data = 'not json' WHERE tenant_id = ?", tenantId);

        receive(text(phoneNumberId, "wamid.Y1", "Are you there?"));

        assertThat(messageRepository.findByTenantIdAndWaMessageId(tenantId, "wamid.Y1")).isPresent();
        assertThat(jdbc.queryForObject("SELECT status FROM webhook_event WHERE payload LIKE '%wamid.Y1%'", String.class))
                .isEqualTo("PROCESSED");
    }

    @Test
    void onASharedNumberTheBotAnswersOnlyChatsThatMentionTheTrigger() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Shared Number Co", "Owner WB4", "owner-wb4@ritarock.test", "password123");
        UUID tenantId = extractTenantId(owner);
        String phoneNumberId = connectWhatsApp(owner, "bot-pn-1004");
        addPrice(owner, "DIRECT_POSTING", "Lagos or Abuja", 15_000_000);
        jdbc.update("UPDATE tenant SET bot_enabled = TRUE, bot_trigger = 'RitaRock', bot_display_name = 'RitaRock EduConsult' WHERE id = ?",
                tenantId);
        String otherUser = "2348050000001";   // e.g. someone replying to a notification sent from this number

        receive(text(phoneNumberId, otherUser, "wamid.S1", "Hello, I did not get my code"));
        receive(text(phoneNumberId, otherUser, "wamid.S2", "menu"));
        outboundMessageSender.sendPending();

        assertThat(messageRepository.findByTenantIdAndWaMessageId(tenantId, "wamid.S1")).isPresent();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM bot_session WHERE tenant_id = ?", Long.class, tenantId)).isZero();

        // A customer from the "Hi RitaRock" link: greeted under the bot's own name.
        receive(text(phoneNumberId, "wamid.S3", "Hi Rita Rock!"));
        outboundMessageSender.sendPending();
        verify(gateway, timeout(5000)).sendButtons(any(), eq("+2348031230001"),
                org.mockito.ArgumentMatchers.contains("Welcome to RitaRock EduConsult"), anyList());

        // Once started, the chat carries on without the word.
        receive(buttonReply(phoneNumberId, "wamid.S4", "line_nysc", "NYSC services"));
        outboundMessageSender.sendPending();
        verify(gateway, timeout(5000)).sendList(any(), eq("+2348031230001"), anyString(), any());

        // The other person was never answered.
        verify(gateway, never()).sendText(any(), eq("+" + otherUser), anyString());
        verify(gateway, never()).sendButtons(any(), eq("+" + otherUser), anyString(), anyList());
        verify(gateway, never()).sendList(any(), eq("+" + otherUser), anyString(), any());
    }

    // ---- helpers ----

    private void addPrice(MockHttpSession owner, String service, String option, long kobo) throws Exception {
        mockMvc.perform(post("/api/v1/prices").session(owner).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"service":"%s","option":"%s","isMedical":false,"priceKobo":%d,"active":true,"sortOrder":1}
                                """.formatted(service, option, kobo)))
                .andExpect(status().isCreated());
        mockMvc.perform(patch("/api/v1/payment-details").session(owner).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountName\":\"RitaRock\",\"accountNumber\":\"0001693372\",\"bankName\":\"Bank78\"}"))
                .andExpect(status().isOk());
    }

    private void receive(String payload) throws Exception {
        postSignedWebhook(payload);
        inboundEventProcessor.processPending();
    }

    private static String envelope(String phoneNumberId, String message) {
        return """
                {"object":"whatsapp_business_account","entry":[{"id":"waba-bot","changes":[{"field":"messages","value":{
                  "messaging_product":"whatsapp",
                  "metadata":{"display_phone_number":"2348000000000","phone_number_id":"%s"},
                  "contacts":[{"profile":{"name":"Ada Customer"},"wa_id":"2348031230001"}],
                  "messages":[%s]}}]}]}
                """.formatted(phoneNumberId, message);
    }

    private static String text(String phoneNumberId, String id, String body) {
        return text(phoneNumberId, "2348031230001", id, body);
    }

    private static String text(String phoneNumberId, String from, String id, String body) {
        return envelope(phoneNumberId, """
                {"from":"%s","id":"%s","timestamp":"1765440000","type":"text","text":{"body":"%s"}}
                """.formatted(from, id, body));
    }

    /** A tap on a reply button, as Meta delivers it. */
    private static String buttonReply(String phoneNumberId, String id, String replyId, String title) {
        return envelope(phoneNumberId, """
                {"context":{"from":"2348000000000","id":"wamid.PREV"},"from":"2348031230001","id":"%s",
                 "timestamp":"1765440001","type":"interactive",
                 "interactive":{"type":"button_reply","button_reply":{"id":"%s","title":"%s"}}}
                """.formatted(id, replyId, title));
    }

    /** A tap on a list row, as Meta delivers it. */
    private static String listReply(String phoneNumberId, String id, String rowId, String title) {
        return envelope(phoneNumberId, """
                {"context":{"from":"2348000000000","id":"wamid.PREV"},"from":"2348031230001","id":"%s",
                 "timestamp":"1765440002","type":"interactive",
                 "interactive":{"type":"list_reply","list_reply":{"id":"%s","title":"%s","description":""}}}
                """.formatted(id, rowId, title));
    }
}
