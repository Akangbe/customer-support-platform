package com.supportplatform.bot;

import com.supportplatform.conversation.Conversation;
import com.supportplatform.conversation.ConversationPriority;
import com.supportplatform.conversation.ConversationRepository;
import com.supportplatform.conversation.ConversationService;
import com.supportplatform.conversation.ConversationStatus;
import com.supportplatform.customer.CustomerRepository;
import com.supportplatform.customer.SimulatorCustomer;
import com.supportplatform.message.Message;
import com.supportplatform.message.MessageDirection;
import com.supportplatform.message.MessageRepository;
import com.supportplatform.user.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** From quote to a confirmed order, staff actions on it, and when the bot must stay quiet. */
class BotOrderFlowTest extends AbstractBotIntegrationTest {

    @Autowired
    private CustomerRepository customerRepository;
    @Autowired
    private ConversationRepository conversationRepository;
    @Autowired
    private ConversationService conversationService;
    @Autowired
    private MessageRepository messageRepository;
    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void screenshotThenConfirmMakesTheOrderPaidAndTellsTheCustomer() throws Exception {
        MockHttpSession owner = ritarockWorkspace("flow-1");
        startNysc(owner, "DIRECT_POSTING");
        tap(owner, "loc_lagos_abuja");
        tap(owner, "med_no");
        JsonNode awaiting = acceptAndGiveDetails(owner);

        assertThat(step(awaiting)).isEqualTo("AWAITING_PAYMENT");
        assertThat(said(awaiting)).contains("₦150,000").contains(ACCOUNT_NUMBER);
        String orderId = awaiting.get("order").get("id").asText();
        String ref = awaiting.get("order").get("ref").asText();
        assertThat(ref).matches("RR-\\d+|ORD-\\d+");

        JsonNode toCheck = image(owner);
        assertThat(step(toCheck)).isEqualTo("PAYMENT_TO_CHECK");
        assertThat(toCheck.get("order").get("status").asText()).isEqualTo("PAYMENT_TO_CHECK");

        // Any staff role may confirm: an Agent does it here.
        MockHttpSession agent = inviteActivateAndLogin(owner, "agent-flow-1@ritarock.test", "Agent One", UserRole.AGENT, "password123");
        mockMvc.perform(get("/api/v1/orders/" + orderId).session(agent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.payments[0].status").value("PENDING_REVIEW"))
                .andExpect(jsonPath("$.fields[?(@.key == 'portalEmail')].value").value("simi@example.com"));
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/payment/confirm").session(agent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.payments[0].reviewedByName").value("Agent One"));
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/payment/confirm").session(agent))
                .andExpect(status().isConflict());

        JsonNode after = poll(owner);
        assertThat(said(after)).contains("Your payment for " + ref + " is confirmed");
        assertThat(step(after)).isEqualTo("DONE");
        assertThat(outboundTexts(owner)).anyMatch(t -> t.contains("is confirmed"));

        assertThat(jdbc.queryForList("SELECT action FROM audit_log WHERE target_id = ?::uuid", String.class, orderId))
                .contains("ORDER_PAYMENT_CONFIRMED");
    }

    @Test
    void aRejectedPaymentGoesBackToAwaitingPaymentWithTheReason() throws Exception {
        MockHttpSession owner = ritarockWorkspace("flow-2");
        startNysc(owner, "INCAMP_REDEPLOYMENT");
        tap(owner, "loc_other");
        text(owner, "Kwara");
        tap(owner, "med_no");
        String orderId = acceptAndGiveDetails(owner).get("order").get("id").asText();
        image(owner);

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/payment/reject").session(owner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Amount does not match\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AWAITING_PAYMENT"))
                .andExpect(jsonPath("$.payments[0].rejectReason").value("Amount does not match"));

        JsonNode after = poll(owner);
        assertThat(said(after)).contains("Amount does not match");
        assertThat(step(after)).isEqualTo("AWAITING_PAYMENT");

        // A second screenshot is accepted.
        assertThat(step(image(owner))).isEqualTo("PAYMENT_TO_CHECK");
    }

    @Test
    void statusMovesForwardOneStepAtATimeAndCancelNeedsAReason() throws Exception {
        MockHttpSession owner = ritarockWorkspace("flow-3");
        startNysc(owner, "OUTCAMP_REDEPLOYMENT");
        tap(owner, "loc_lagos_abuja");
        tap(owner, "med_no");
        String orderId = acceptAndGiveDetails(owner).get("order").get("id").asText();

        // Not paid yet: no manual move.
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/status").session(owner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"IN_PROGRESS\"}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/cancel").session(owner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/cancel").session(owner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Customer changed their mind\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        // The bot no longer asks the customer to pay for it.
        JsonNode next = text(owner, "hello?");
        assertThat(said(next)).contains("no longer open");
        assertThat(step(next)).isEqualTo("CHOOSE_LINE");
    }

    @Test
    void theOrderQueueFiltersAndCounts() throws Exception {
        MockHttpSession owner = ritarockWorkspace("flow-4");
        startNysc(owner, "DIRECT_POSTING");
        tap(owner, "loc_lagos_abuja");
        tap(owner, "med_yes");
        String ref = acceptAndGiveDetails(owner).get("order").get("ref").asText();

        mockMvc.perform(get("/api/v1/orders").session(owner).param("status", "AWAITING_PAYMENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].ref").value(ref))
                .andExpect(jsonPath("$.items[0].isMedical").value(true))
                .andExpect(jsonPath("$.items[0].priceKobo").value(17_000_000))
                .andExpect(jsonPath("$.countsByStatus.AWAITING_PAYMENT").value(1));
        mockMvc.perform(get("/api/v1/orders").session(owner).param("search", ref.toLowerCase()))
                .andExpect(jsonPath("$.total").value(1));
        mockMvc.perform(get("/api/v1/orders").session(owner).param("search", "RR-0"))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(get("/api/v1/orders").session(owner).param("service", "NERD_REGISTRATION"))
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(get("/api/v1/orders").session(owner).param("status", "NOT_A_STATUS"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theBotStaysSilentOnceAPersonHasTheChat() throws Exception {
        MockHttpSession owner = ritarockWorkspace("flow-5");
        UUID tenantId = extractTenantId(owner);
        reset(owner);
        text(owner, "hi");

        UUID ownerId = UUID.fromString(extractUserId(owner));
        Conversation conversation = simulatorConversation(tenantId);
        conversationService.assign(tenantId, ownerId, UserRole.OWNER, conversation.getId(), ownerId);

        JsonNode reply = tap(owner, "line_nysc");
        assertThat(reply.get("outbound")).isEmpty();
        assertThat(step(reply)).isEqualTo("CHOOSE_LINE");
    }

    @Test
    void aHandOffRaisesThePriorityAndClosingTheChatStartsTheBotAfresh() throws Exception {
        MockHttpSession owner = ritarockWorkspace("flow-6");
        UUID tenantId = extractTenantId(owner);
        reset(owner);
        text(owner, "hi");
        JsonNode handedOff = text(owner, "human");
        assertThat(handedOff.get("state").get("handedOff").asBoolean()).isTrue();
        assertThat(said(handedOff)).contains("member of our team");
        assertThat(simulatorConversation(tenantId).getPriority()).isEqualTo(ConversationPriority.HIGH);

        assertThat(text(owner, "still there?").get("outbound")).isEmpty();
        assertThat(text(owner, "menu").get("outbound")).isEmpty();

        conversationService.close(tenantId, simulatorConversation(tenantId).getId());
        JsonNode fresh = text(owner, "hi");
        assertThat(step(fresh)).isEqualTo("CHOOSE_LINE");
        assertThat(fresh.get("state").get("handedOff").asBoolean()).isFalse();
    }

    @Test
    void onlyOwnerOrAdminCanChangePricesOrUseTheSimulator() throws Exception {
        MockHttpSession owner = ritarockWorkspace("flow-7");
        MockHttpSession agent = inviteActivateAndLogin(owner, "agent-flow-7@ritarock.test", "Agent Seven", UserRole.AGENT, "password123");
        MockHttpSession admin = inviteActivateAndLogin(owner, "admin-flow-7@ritarock.test", "Admin Seven", UserRole.ADMIN, "password123");

        mockMvc.perform(get("/api/v1/prices").session(agent)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/prices").session(agent).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"service\":\"RELOCATION\",\"isMedical\":false,\"priceKobo\":10000000,\"active\":true,\"sortOrder\":1}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/payment-details").session(agent)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/simulator/message").session(agent).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"TEXT\",\"text\":\"hi\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/orders").session(agent)).andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/prices").session(admin)).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/prices").session(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"service\":\"DIRECT_POSTING\",\"option\":\"Other states\",\"isMedical\":false,\"priceKobo\":10000000,\"active\":true,\"sortOrder\":1}"))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/simulator/message").session(admin).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"TEXT\",\"text\":\"hi\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void orderAnswersAreEncryptedAtRest() throws Exception {
        MockHttpSession owner = ritarockWorkspace("flow-8");
        startNysc(owner, "DIRECT_POSTING");
        tap(owner, "loc_lagos_abuja");
        tap(owner, "med_no");
        String orderId = acceptAndGiveDetails(owner).get("order").get("id").asText();

        List<String> stored = jdbc.queryForList("SELECT value_encrypted FROM order_field WHERE order_id = ?::uuid", String.class, orderId);
        assertThat(stored).isNotEmpty().noneMatch(v -> v.contains("simi@example.com") || v.contains("Simi Customer"));
    }

    private Conversation simulatorConversation(UUID tenantId) {
        UUID customerId = customerRepository.findByTenantIdAndPhone(tenantId, SimulatorCustomer.PHONE).orElseThrow().getId();
        return conversationRepository.findFirstByTenantIdAndCustomerIdAndStatusIn(tenantId, customerId,
                List.of(ConversationStatus.OPEN, ConversationStatus.ASSIGNED)).orElseThrow();
    }

    private List<String> outboundTexts(MockHttpSession owner) {
        UUID tenantId = extractTenantId(owner);
        Conversation conversation = simulatorConversation(tenantId);
        return messageRepository.findAllByTenantIdAndConversationId(tenantId, conversation.getId(), Pageable.unpaged())
                .getContent().stream()
                .filter(m -> m.getDirection() == MessageDirection.OUTBOUND)
                .map(Message::getBody)
                .toList();
    }
}
