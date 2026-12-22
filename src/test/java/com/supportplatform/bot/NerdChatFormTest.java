package com.supportplatform.bot;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** NERD details and documents, sent as chat messages instead of through a web form. */
class NerdChatFormTest extends AbstractBotIntegrationTest {

    static final String FILLED = NerdChatForm.TEXT
            .replace("FIRST NAME :", "FIRST NAME : Zainab")
            .replace("SURNAME :", "SURNAME : Umar")
            .replace("NIN NUMBER :", "NIN NUMBER : 12345678901")
            .replace("PHONE NUMBER :", "PHONE NUMBER : 08031234567");

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void onlyAFilledFormCountsAsOne() {
        assertThat(NerdChatForm.isFilled(FILLED)).isTrue();
        assertThat(NerdChatForm.isFilled(FILLED.replace('\n', ' '))).isTrue();
        assertThat(NerdChatForm.isFilled(NerdChatForm.TEXT)).isFalse();
        assertThat(NerdChatForm.isFilled("My first name is Zainab, 08031234567 08031234567")).isFalse();
        assertThat(NerdChatForm.isFilled("")).isFalse();
        assertThat(NerdChatForm.TEXT.length()).isLessThan(4096); // WhatsApp's limit for one text message
    }

    @Test
    void theFormIsAMessageOfItsOwnWithNoLink() throws Exception {
        JsonNode sent = nerdOrder("chat-1");

        assertThat(sent.get("outbound")).hasSize(2);
        assertThat(sent.get("outbound").get(1).get("text").asText()).isEqualTo(NerdChatForm.TEXT);
        assertThat(said(sent)).doesNotContain("http").doesNotContain("/f/nerd/");
        assertThat(sent.get("order").get("status").asText()).isEqualTo("AWAITING_PAYMENT");
    }

    @Test
    void documentPhotosAreNotTakenAsThePayment() throws Exception {
        nerdOrder("chat-2");

        JsonNode details = text(owner, FILLED);
        assertThat(said(details)).contains("we have your details").doesNotContain(ACCOUNT_NUMBER);
        for (int i = 0; i < 3; i++) {
            JsonNode photo = image(owner);
            assertThat(photo.get("outbound")).isEmpty();
            assertThat(photo.get("order").get("status").asText()).isEqualTo("AWAITING_PAYMENT");
        }

        JsonNode pay = tap(owner, "nerd_sent");
        assertThat(step(pay)).isEqualTo("AWAITING_PAYMENT");
        assertThat(said(pay)).contains("₦12,000").contains(ACCOUNT_NUMBER);
        assertThat(jdbc.queryForObject("SELECT form_status FROM orders WHERE tenant_id = ?", String.class, tenantId))
                .isEqualTo("SUBMITTED");

        assertThat(step(image(owner))).isEqualTo("PAYMENT_TO_CHECK");
    }

    @Test
    void aDocumentPhotoIsNotPaymentForAnotherOrderEither() throws Exception {
        workspace("chat-3");
        startNysc(owner, "DIRECT_POSTING");
        tap(owner, "loc_lagos_abuja");
        tap(owner, "med_no");
        acceptAndGiveDetails(owner);   // an NYSC order now waits for payment
        tap(owner, "line_nerd");
        tap(owner, "nerd_yes");

        image(owner);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM order_payment WHERE tenant_id = ?", Long.class, tenantId)).isZero();
    }

    @Test
    void sayingDoneTooEarlyIsQuestionedOnceThenBelieved() throws Exception {
        nerdOrder("chat-4");

        text(owner, NerdChatForm.TEXT);   // the empty form, sent back as it was
        JsonNode early = text(owner, "Done");
        assertThat(step(early)).isEqualTo("NERD_FORM_SENT");
        assertThat(said(early)).contains("your filled form and documents").doesNotContain(ACCOUNT_NUMBER);

        JsonNode again = text(owner, "I've sent everything");
        assertThat(step(again)).isEqualTo("AWAITING_PAYMENT");
        assertThat(said(again)).contains(ACCOUNT_NUMBER);
    }

    @Test
    void aGreetingGetsTheFormAgainUntilTheDetailsAreIn() throws Exception {
        nerdOrder("chat-5");

        JsonNode back = text(owner, "hi");
        assertThat(step(back)).isEqualTo("NERD_FORM_SENT");
        assertThat(said(back)).contains("Welcome back").contains(NerdChatForm.TEXT).doesNotContain("/f/nerd/");

        text(owner, FILLED);
        assertThat(said(text(owner, "good morning"))).contains("We have your details").contains("5 documents")
                .doesNotContain("MATRICULATION NUMBER");
    }

    @Test
    void whatCameInWhileAPersonHadTheChatStillCounts() throws Exception {
        nerdOrder("chat-6");
        text(owner, "agent");
        text(owner, FILLED);
        image(owner);

        JsonNode pay = tap(owner, "nerd_sent");
        assertThat(step(pay)).isEqualTo("AWAITING_PAYMENT");
        assertThat(said(pay)).contains(ACCOUNT_NUMBER);
    }

    @Test
    void aCancelledOrderIsNotCarriedOn() throws Exception {
        nerdOrder("chat-7");
        jdbc.update("UPDATE orders SET status = 'CANCELLED' WHERE tenant_id = ?", tenantId);

        assertThat(said(text(owner, FILLED))).contains("no longer open").doesNotContain(ACCOUNT_NUMBER);
    }

    // ---- helpers ----

    private MockHttpSession owner;
    private UUID tenantId;

    private void workspace(String key) throws Exception {
        owner = ritarockWorkspace(key);
        tenantId = extractTenantId(owner);
    }

    /** From "NERD registration" to the form message; returns the bot's answer to "Get the form". */
    private JsonNode nerdOrder(String key) throws Exception {
        workspace(key);
        text(owner, "hi");
        tap(owner, "line_nerd");
        JsonNode sent = tap(owner, "nerd_yes");
        assertThat(step(sent)).isEqualTo("NERD_FORM_SENT");
        return sent;
    }
}
