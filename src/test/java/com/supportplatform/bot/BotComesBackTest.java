package com.supportplatform.bot;

import com.supportplatform.conversation.ConversationService;
import com.supportplatform.message.MessageService;
import com.supportplatform.user.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import tools.jackson.databind.JsonNode;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** When the bot steps back for a person, and when a customer gets it back. */
class BotComesBackTest extends AbstractBotIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private MessageService messageService;
    @Autowired
    private ConversationService conversationService;

    private MockHttpSession owner;
    private UUID tenantId;
    private UUID ownerId;

    private void workspace(String key) throws Exception {
        owner = ritarockWorkspace("back-" + key);
        tenantId = extractTenantId(owner);
        ownerId = UUID.fromString(extractUserId(owner));
        reset(owner);
    }

    @Test
    void aGreetingOrAMenuTapWorksAfterAHandOffNobodyAnswered() throws Exception {
        workspace("1");
        text(owner, "hi");
        tap(owner, "agent");

        JsonNode greeted = text(owner, "Dear Ritarock");
        assertMenu(greeted);
        assertThat(said(greeted)).contains("still reply to you here");
        assertThat(greeted.get("state").get("handedOff").asBoolean()).isFalse();

        tap(owner, "agent");
        JsonNode tapped = tap(owner, "line_nysc");
        assertThat(step(tapped)).isEqualTo("NYSC_SERVICE");
        assertThat(said(tapped)).contains("Which NYSC service");

        tap(owner, "agent");
        assertMenu(text(owner, "menu"));
    }

    /** The chat that was reported: a person said hello, and the bot then ignored its own buttons for good. */
    @Test
    void thePersonIsNotInterruptedAndTheBotIsBackOnceTheyStop() throws Exception {
        workspace("2");
        text(owner, "hi");
        tap(owner, "agent");
        staffWrites("Hello");

        assertSilent(text(owner, "Hi"));
        assertSilent(text(owner, "Dear Ritarock"));

        hoursPass(12);
        assertMenu(text(owner, "hi"));

        staffWrites("dear ritarock");
        assertSilent(text(owner, "hello"));
        JsonNode tapped = tap(owner, "line_nysc");
        assertThat(step(tapped)).isEqualTo("NYSC_SERVICE");
        // Called back, it carries on: the answer may be typed.
        assertThat(step(text(owner, "direct posting"))).isEqualTo("NYSC_LOCATION");
    }

    @Test
    void theBotDoesNotTalkOverSomeoneWhoRepliesWithoutClaiming() throws Exception {
        workspace("3");
        text(owner, "hi");
        staffWrites("Good day, how may I help?");

        assertSilent(text(owner, "I want to ask about my posting"));
        assertSilent(text(owner, "yes"));
    }

    @Test
    void aWaitingCustomerIsToldTheTeamHasTheMessageButOnlyOnceInAWhile() throws Exception {
        workspace("4");
        text(owner, "hi");
        tap(owner, "agent");
        assertSilent(text(owner, "I need relocation to Kano"));

        hoursPass(3);
        JsonNode held = text(owner, "is anyone there?");
        assertThat(said(held)).contains("Our team has your message");
        assertThat(held.get("state").get("handedOff").asBoolean()).isTrue();
        assertSilent(text(owner, "hmm, please reply"));

        hoursPass(3);
        assertSilent(text(owner, "ok thank you"));
    }

    @Test
    void aClaimedChatIsLeftAloneForLongerAndOnlyAGreetingOrATapBringsTheBotBack() throws Exception {
        workspace("5");
        text(owner, "hi");
        conversationService.assign(tenantId, ownerId, UserRole.OWNER, conversationId(), ownerId);

        assertSilent(text(owner, "hi"));
        assertSilent(tap(owner, "line_nysc"));
        hoursPass(1);
        assertSilent(tap(owner, "line_nysc"));
        hoursPass(2);
        assertSilent(text(owner, "any update on my posting?"));
        assertMenu(text(owner, "good morning"));
        assertThat(step(tap(owner, "line_nysc"))).isEqualTo("NYSC_SERVICE");
        assertThat(jdbc.queryForObject("SELECT status FROM conversation WHERE id = ?", String.class, conversationId()))
                .isEqualTo("ASSIGNED");

        // The person writes again: the chat is theirs again.
        staffWrites("Sorry for the delay");
        assertSilent(text(owner, "hi"));
    }

    @Test
    void aClaimFromBeforeThisVersionStillCounts() throws Exception {
        workspace("6");
        text(owner, "hi");
        conversationService.assign(tenantId, ownerId, UserRole.OWNER, conversationId(), ownerId);
        jdbc.update("UPDATE bot_session SET person_at = NULL WHERE tenant_id = ?", tenantId);

        assertSilent(text(owner, "any update on my posting?"));
        assertMenu(text(owner, "hi"));
    }

    @Test
    void greetingInTheMiddleOfAQuoteShowsTheMenuAndIsNoMistake() throws Exception {
        workspace("7");
        startNysc(owner, "DIRECT_POSTING");
        assertMenu(text(owner, "hello"));
        // A second greeting straight after gets no second menu, and no hand-off.
        assertSilent(text(owner, "good morning"));
        assertThat(step(tap(owner, "line_nerd"))).isEqualTo("NERD_QUOTE");
        // A button from an older message still works.
        assertThat(step(pick(owner, "svc_DIRECT_POSTING"))).isEqualTo("NYSC_LOCATION");
    }

    @Test
    void aServiceNamedInTheFirstMessageIsUnderstood() throws Exception {
        workspace("8");
        assertThat(step(text(owner, "Good day, I need direct posting please"))).isEqualTo("NYSC_LOCATION");
    }

    @Test
    void aReturningCustomerIsRemindedOfTheirOrderNotStartedAgain() throws Exception {
        workspace("9");
        startNysc(owner, "DIRECT_POSTING");
        tap(owner, "loc_lagos_abuja");
        tap(owner, "med_no");
        tap(owner, "quote_yes");
        JsonNode form = text(owner, "hi");
        assertThat(step(form)).isEqualTo("NYSC_FORM_SENT");
        assertThat(said(form)).contains("waiting for your form").contains("/f/nysc/");

        send(owner, Map.of("type", "FORM_SUBMITTED"));
        JsonNode pay = text(owner, "good morning");
        assertThat(step(pay)).isEqualTo("AWAITING_PAYMENT");
        assertThat(said(pay)).contains("Welcome back").contains(ACCOUNT_NUMBER);
        assertThat(said(text(owner, "ok thank you"))).contains("Alright").doesNotContain(ACCOUNT_NUMBER);

        image(owner);
        assertThat(said(text(owner, "hi"))).contains("still checking your payment");
        assertThat(count("SELECT count(*) FROM orders WHERE tenant_id = ?")).isEqualTo(1);
    }

    @Test
    void anOrderTakesOneFormHoweverManyLinksWereSent() throws Exception {
        workspace("10");
        startNysc(owner, "DIRECT_POSTING");
        tap(owner, "loc_lagos_abuja");
        tap(owner, "med_no");
        String first = link(tap(owner, "quote_yes"));
        String second = link(text(owner, "hi"));
        assertThat(second).isNotEqualTo(first);
        send(owner, Map.of("type", "FORM_SUBMITTED"));

        for (String token : new String[]{first, second}) {
            mockMvc.perform(post("/api/v1/public/forms/" + token + "/submit").contentType(MediaType.APPLICATION_JSON)
                    .content("{\"fields\":{},\"files\":{},\"consent\":true}")).andExpect(status().isGone());
        }
    }

    @Test
    void aPaymentScreenshotIsNeverLostToAHandOffOrTheMenu() throws Exception {
        workspace("11");
        orderReadyToPay();
        tap(owner, "agent");
        JsonNode afterHandOff = image(owner);
        assertThat(said(afterHandOff)).contains("received your payment screenshot");
        assertThat(afterHandOff.get("order").get("status").asText()).isEqualTo("PAYMENT_TO_CHECK");

        workspace("12");
        orderReadyToPay();
        text(owner, "menu");
        JsonNode afterMenu = image(owner);
        assertThat(said(afterMenu)).contains("received your payment screenshot");
        assertThat(afterMenu.get("order").get("status").asText()).isEqualTo("PAYMENT_TO_CHECK");
    }

    @Test
    void aPictureSentToAPersonIsNotTakenForAPayment() throws Exception {
        workspace("13");
        orderReadyToPay();
        tap(owner, "agent");
        staffWrites("Please send a photo of your call-up letter");
        assertSilent(image(owner));
        assertThat(count("SELECT count(*) FROM order_payment WHERE tenant_id = ?")).isZero();
    }

    /** On a number with other uses, "Hi" may be meant for those: nothing changes there. */
    @Test
    void onASharedNumberAHandedOffChatStaysSilentUntilItIsClosed() throws Exception {
        workspace("14");
        jdbc.update("UPDATE tenant SET bot_trigger = 'RitaRock' WHERE id = ?", tenantId);
        text(owner, "hi");
        tap(owner, "agent");
        hoursPass(5);
        assertSilent(text(owner, "hi"));
        assertSilent(text(owner, "menu"));
        assertSilent(tap(owner, "line_nysc"));
        assertSilent(text(owner, "are you there?"));
    }

    // ---- helpers ----

    private void orderReadyToPay() throws Exception {
        startNysc(owner, "DIRECT_POSTING");
        tap(owner, "loc_lagos_abuja");
        tap(owner, "med_no");
        acceptAndGiveDetails(owner);
    }

    /** A reply from the inbox. The simulator shows it too, so it is read off here. */
    private void staffWrites(String body) throws Exception {
        messageService.sendOutbound(tenantId, conversationId(), ownerId, body);
        poll(owner);
    }

    private UUID conversationId() {
        return jdbc.queryForObject("SELECT id FROM conversation WHERE tenant_id = ? AND status <> 'CLOSED'", UUID.class, tenantId);
    }

    private long count(String sql) {
        return jdbc.queryForObject(sql, Long.class, tenantId);
    }

    private void hoursPass(int hours) {
        jdbc.update("UPDATE message SET created_at = created_at - make_interval(hours => ?) WHERE tenant_id = ?", hours, tenantId);
        jdbc.update("UPDATE conversation SET last_outbound_at = last_outbound_at - make_interval(hours => ?) WHERE tenant_id = ?", hours, tenantId);
        jdbc.update("""
                UPDATE bot_session SET updated_at = updated_at - make_interval(hours => ?), person_at = person_at - make_interval(hours => ?),
                       handed_off_at = handed_off_at - make_interval(hours => ?),
                       resumed_at = resumed_at - make_interval(hours => ?), sim_cursor = sim_cursor - make_interval(hours => ?)
                WHERE tenant_id = ?""", hours, hours, hours, hours, hours, tenantId);
    }

    private static String link(JsonNode reply) {
        return said(reply).replaceAll("(?s).*/f/nysc/([A-Za-z0-9_-]+).*", "$1");
    }

    private static void assertSilent(JsonNode reply) {
        assertThat(reply.get("outbound")).isEmpty();
    }

    private static void assertMenu(JsonNode reply) {
        assertThat(step(reply)).isEqualTo("CHOOSE_LINE");
        assertThat(said(reply)).contains("What can we help you with today?");
        assertThat(reply.get("outbound").get(0).get("buttons")).hasSize(3);
    }
}
