package com.supportplatform.bot;

import com.supportplatform.storage.AbstractStorageIntegrationTest;
import com.supportplatform.whatsapp.OutboundMessageSender;
import org.junit.jupiter.api.AfterEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Shared setup for bot tests (docs/ritarock-bot.md): a workspace with
 * RitaRock's price list and bank details, entered through the same API an
 * Owner uses, and helpers to chat with the bot through the simulator. The
 * simulator runs the real bot code; only the WhatsApp call is skipped.
 */
public abstract class AbstractBotIntegrationTest extends AbstractStorageIntegrationTest {

    /** RitaRock's prices in naira, as in scripts/seed-ritarock-bot.sql. Option null = any place. */
    protected record Price(String service, String option, boolean medical, long naira) {
    }

    protected static final List<Price> RITAROCK_PRICES = List.of(
            new Price("DIRECT_POSTING", "Lagos or Abuja", false, 150_000),
            new Price("DIRECT_POSTING", "Other states", false, 120_000),
            new Price("DIRECT_POSTING", null, true, 170_000),
            new Price("INCAMP_REDEPLOYMENT", "Lagos or Abuja", false, 140_000),
            new Price("INCAMP_REDEPLOYMENT", "Other states", false, 110_000),
            new Price("OUTCAMP_REDEPLOYMENT", "Lagos or Abuja", false, 160_000),
            new Price("OUTCAMP_REDEPLOYMENT", "Other states", false, 120_000),
            new Price("INCAMP_PPA_POSTING", "Lagos", false, 45_000),
            new Price("INCAMP_PPA_POSTING", "Oyo", false, 60_000),
            new Price("INCAMP_PPA_POSTING", "Ogun", false, 40_000),
            new Price("INCAMP_PPA_POSTING", "Osun", false, 55_000),
            new Price("INCAMP_PPA_POSTING", "Abuja", false, 40_000),
            new Price("INCAMP_PPA_POSTING", "Ondo", false, 50_000),
            new Price("INCAMP_PPA_POSTING", "Rivers", false, 50_000),
            new Price("NERD_REGISTRATION", null, false, 12_000));

    protected static final String ACCOUNT_NUMBER = "0001693372";

    @Autowired
    private OutboundMessageSender pendingSender;

    /**
     * Sends what the bot queued. Tests run with the background sender off,
     * and the sender takes the oldest {@link OutboundMessageSender#BATCH_SIZE}
     * pending messages: hundreds of bot replies left PENDING here would fill
     * every later test class's batch and keep its own message from going out.
     * The simulator's messages never reach WhatsApp, so this calls no gateway.
     */
    @AfterEach
    void sendWhatTheBotQueued() {
        for (int batches = 0; batches < 100 && pendingSender.sendPending() == OutboundMessageSender.BATCH_SIZE; batches++) {
            // keep going until a batch comes back short
        }
    }

    /** A new workspace with RitaRock's prices and bank details; returns the Owner's session. */
    protected MockHttpSession ritarockWorkspace(String key) throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("RitaRock " + key, "Owner " + key,
                "owner-" + key + "@ritarock.test", "password123");
        int sort = 0;
        for (Price p : RITAROCK_PRICES) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("service", p.service());
            body.put("option", p.option());
            body.put("isMedical", p.medical());
            body.put("priceKobo", p.naira() * 100);
            body.put("active", true);
            body.put("sortOrder", sort += 10);
            mockMvc.perform(post("/api/v1/prices").session(owner).contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(body)))
                    .andExpect(status().isCreated());
        }
        mockMvc.perform(patch("/api/v1/payment-details").session(owner).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"accountName":"The Ritarock Enterprise","accountNumber":"%s","bankName":"Bank78"}
                                """.formatted(ACCOUNT_NUMBER)))
                .andExpect(status().isOk());
        return owner;
    }

    protected JsonNode text(MockHttpSession session, String text) throws Exception {
        return send(session, Map.of("type", "TEXT", "text", text));
    }

    protected JsonNode tap(MockHttpSession session, String id) throws Exception {
        return send(session, Map.of("type", "BUTTON", "id", id, "title", id));
    }

    protected JsonNode pick(MockHttpSession session, String id) throws Exception {
        return send(session, Map.of("type", "LIST", "id", id, "title", id));
    }

    protected JsonNode image(MockHttpSession session) throws Exception {
        return send(session, Map.of("type", "IMAGE", "fileName", "receipt.png"));
    }

    protected JsonNode send(MockHttpSession session, Map<String, String> input) throws Exception {
        String body = mockMvc.perform(post("/api/v1/simulator/message").session(session)
                        .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(input)))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    protected JsonNode poll(MockHttpSession session) throws Exception {
        return objectMapper.readTree(mockMvc.perform(get("/api/v1/simulator").session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    protected void reset(MockHttpSession session) throws Exception {
        mockMvc.perform(post("/api/v1/simulator/reset").session(session)).andExpect(status().isOk());
    }

    protected static String step(JsonNode response) {
        return response.get("state").get("step").asText();
    }

    /** Every bot message text in the response, joined. */
    protected static String said(JsonNode response) {
        StringBuilder all = new StringBuilder();
        response.get("outbound").forEach(m -> all.append(m.get("text").asText()).append('\n'));
        return all.toString();
    }

    /** The id of the list row titled {@code title} in the last list the bot sent. */
    protected static String rowId(JsonNode response, String title) {
        for (JsonNode message : response.get("outbound")) {
            JsonNode list = message.get("list");
            if (list == null || list.isNull()) {
                continue;
            }
            for (JsonNode section : list.get("sections")) {
                for (JsonNode row : section.get("rows")) {
                    if (row.get("title").asText().equals(title)) {
                        return row.get("id").asText();
                    }
                }
            }
        }
        throw new AssertionError("No list row titled " + title + " in " + response);
    }

    /** Greeting → NYSC → a service, leaving the bot at its location question. */
    protected JsonNode startNysc(MockHttpSession session, String service) throws Exception {
        reset(session);
        text(session, "hi");
        tap(session, "line_nysc");
        return pick(session, "svc_" + service);
    }

    /** From a quote to an order awaiting payment, giving every detail the bot asks for. */
    protected JsonNode acceptAndGiveDetails(MockHttpSession session) throws Exception {
        tap(session, "quote_yes");
        text(session, "Ada Okafor");
        tap(session, "phone_same");
        text(session, "ada@example.com");
        return text(session, "Call-up number NYSC/ABC/2026/001");
    }
}
