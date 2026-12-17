package com.supportplatform.notification;

import com.supportplatform.apikey.AbstractApiKeyIntegrationTest;
import com.supportplatform.conversation.Conversation;
import com.supportplatform.conversation.ConversationRepository;
import com.supportplatform.customer.Customer;
import com.supportplatform.customer.CustomerRepository;
import com.supportplatform.whatsapp.SendResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Optional {@code text}: free-form inside the customer's 24-hour window, the template otherwise. */
class NotificationTextFallbackTest extends AbstractApiKeyIntegrationTest {

    @MockitoBean
    private com.supportplatform.whatsapp.WhatsAppGateway gateway;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private ConversationRepository conversationRepository;

    @Autowired
    private NotificationLogRepository notificationLogRepository;

    @Test
    void textIsSentInsteadOfTheTemplateWhileTheWindowIsOpen() throws Exception {
        Setup s = setUp(1);
        customerWroteAgo(s.tenantId, "+2348000000001", Duration.ofHours(2));
        when(gateway.sendText(any(), anyString(), anyString())).thenReturn(SendResult.success("wamid.TEXT1"));

        MvcResult result = send(s.key, "+2348000000001", "Your order #123 has shipped")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("SENT"))
                .andExpect(jsonPath("$.sendMode").value("TEXT"))
                .andExpect(jsonPath("$.metaMessageId").value("wamid.TEXT1"))
                .andReturn();

        verify(gateway).sendText(any(), eq("+2348000000001"), eq("Your order #123 has shipped"));
        verify(gateway, never()).sendTemplate(any(), anyString(), anyString(), anyString(), any(), any());

        UUID id = notificationId(result);
        assertThat(notificationLogRepository.findById(id).orElseThrow().getSendMode())
                .isEqualTo(NotificationSendMode.TEXT);
        mockMvc.perform(get("/api/v1/notifications/" + id).header("Authorization", "Bearer " + s.key))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sendMode").value("TEXT"));
    }

    @Test
    void theTemplateIsSentWhenTheCustomerHasNeverWritten() throws Exception {
        Setup s = setUp(2);
        when(gateway.sendTemplate(any(), anyString(), anyString(), anyString(), any(), any()))
                .thenReturn(SendResult.success("wamid.TPL2"));

        send(s.key, "+2348000000002", "Your order #123 has shipped")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.sendMode").value("TEMPLATE"));

        verify(gateway, never()).sendText(any(), anyString(), anyString());
        verify(gateway).sendTemplate(any(), eq("+2348000000002"), eq("order_shipped"), anyString(), any(), any());
    }

    @Test
    void theTemplateIsSentOnceTheWindowHasClosed() throws Exception {
        Setup s = setUp(3);
        customerWroteAgo(s.tenantId, "+2348000000003", Duration.ofHours(25));
        when(gateway.sendTemplate(any(), anyString(), anyString(), anyString(), any(), any()))
                .thenReturn(SendResult.success("wamid.TPL3"));

        send(s.key, "+2348000000003", "Your order #123 has shipped")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.sendMode").value("TEMPLATE"));

        verify(gateway, never()).sendText(any(), anyString(), anyString());
    }

    @Test
    void theLastMinutesOfTheWindowCountAsClosed() throws Exception {
        Setup s = setUp(4);
        customerWroteAgo(s.tenantId, "+2348000000004", Duration.ofHours(23).plusMinutes(55));
        when(gateway.sendTemplate(any(), anyString(), anyString(), anyString(), any(), any()))
                .thenReturn(SendResult.success("wamid.TPL4"));

        send(s.key, "+2348000000004", "Your order #123 has shipped")
                .andExpect(jsonPath("$.sendMode").value("TEMPLATE"));

        verify(gateway, never()).sendText(any(), anyString(), anyString());
    }

    @Test
    void aRejectedTextFallsBackToTheTemplate() throws Exception {
        Setup s = setUp(5);
        customerWroteAgo(s.tenantId, "+2348000000005", Duration.ofHours(1));
        when(gateway.sendText(any(), anyString(), anyString())).thenReturn(SendResult.failure("(#131047) Re-engagement message"));
        when(gateway.sendTemplate(any(), anyString(), anyString(), anyString(), any(), any()))
                .thenReturn(SendResult.success("wamid.TPL5"));

        send(s.key, "+2348000000005", "Your order #123 has shipped")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.sendMode").value("TEMPLATE"))
                .andExpect(jsonPath("$.metaMessageId").value("wamid.TPL5"));
    }

    @Test
    void withoutTextAnOpenWindowChangesNothing() throws Exception {
        Setup s = setUp(6);
        customerWroteAgo(s.tenantId, "+2348000000006", Duration.ofHours(1));
        when(gateway.sendTemplate(any(), anyString(), anyString(), anyString(), any(), any()))
                .thenReturn(SendResult.success("wamid.TPL6"));

        mockMvc.perform(post("/api/v1/notifications/send")
                        .header("Authorization", "Bearer " + s.key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(sendRequestBody("+2348000000006", "order_shipped")))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.sendMode").value("TEMPLATE"));

        verify(gateway, never()).sendText(any(), anyString(), anyString());
    }

    @Test
    void theTemplateIsStillCheckedWhenTextWillBeUsed() throws Exception {
        Setup s = setUp(7);
        customerWroteAgo(s.tenantId, "+2348000000007", Duration.ofHours(1));

        mockMvc.perform(post("/api/v1/notifications/send")
                        .header("Authorization", "Bearer " + s.key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"recipient":"+2348000000007","templateName":"not_on_the_allowlist","text":"hi"}
                                """))
                .andExpect(status().is4xxClientError());

        verify(gateway, never()).sendText(any(), anyString(), anyString());
    }

    @Test
    void anotherTenantsCustomerDoesNotOpenTheWindow() throws Exception {
        Setup mine = setUp(8);
        Setup theirs = setUp(9);
        customerWroteAgo(theirs.tenantId, "+2348000000008", Duration.ofHours(1));
        when(gateway.sendTemplate(any(), anyString(), anyString(), anyString(), any(), any()))
                .thenReturn(SendResult.success("wamid.TPL8"));

        send(mine.key, "+2348000000008", "Your order #123 has shipped")
                .andExpect(jsonPath("$.sendMode").value("TEMPLATE"));

        verify(gateway, never()).sendText(any(), anyString(), anyString());
    }

    private record Setup(UUID tenantId, String key) {
    }

    private Setup setUp(int n) throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Text Co " + n, "Text Owner " + n,
                "text-owner-" + n + "@example.com", "password123");
        connectWhatsApp(owner, "text-pn-" + n);
        approveTemplate(owner, "order_shipped");
        return new Setup(extractTenantId(owner), issueApiKey(owner, "Sender"));
    }

    private void customerWroteAgo(UUID tenantId, String phone, Duration ago) {
        Customer customer = customerRepository.save(new Customer(tenantId, phone, "Ada"));
        Conversation conversation = new Conversation(tenantId, customer.getId());
        conversation.recordInboundAt(Instant.now().minus(ago));
        conversationRepository.save(conversation);
    }

    private org.springframework.test.web.servlet.ResultActions send(String key, String recipient, String text) throws Exception {
        return mockMvc.perform(post("/api/v1/notifications/send")
                .header("Authorization", "Bearer " + key)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"recipient":"%s","templateName":"order_shipped","text":"%s"}
                        """.formatted(recipient, text)));
    }

    private UUID notificationId(MvcResult result) throws Exception {
        JsonNode body = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(body.get("notificationId").asText());
    }
}
