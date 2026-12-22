package com.supportplatform.bot;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.mock.web.MockHttpSession;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;

/** A customer who types every answer gets the same order as one who taps. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BotTypedReplyTest extends AbstractBotIntegrationTest {

    private MockHttpSession owner;

    @BeforeAll
    void workspace() throws Exception {
        owner = ritarockWorkspace("typed");
    }

    @Test
    void anNyscOrderTypedFromStartToFinish() throws Exception {
        reset(owner);
        text(owner, "hi");
        assertThat(step(text(owner, "NYSC"))).isEqualTo("NYSC_SERVICE");
        assertThat(step(text(owner, "direct posting"))).isEqualTo("NYSC_LOCATION");
        assertThat(step(text(owner, "Kaduna"))).isEqualTo("NYSC_MEDICAL");
        JsonNode quote = text(owner, "no");
        assertThat(said(quote)).contains("Direct posting (Other states): ₦120,000");

        JsonNode form = text(owner, "Yes");
        assertThat(step(form)).isEqualTo("NYSC_FORM_SENT");
        assertThat(said(form)).contains("/f/nysc/").contains("never in this chat").doesNotContain("didn't get that");
        assertThat(form.get("order").get("status").asText()).isEqualTo("AWAITING_PAYMENT");
    }

    @Test
    void aNerdOrderTypedFromTheFirstMessage() throws Exception {
        reset(owner);
        JsonNode quote = text(owner, "Hello, I want NERD registration");
        assertThat(step(quote)).isEqualTo("NERD_QUOTE");
        assertThat(said(quote)).contains("Welcome to").contains("₦12,000");

        JsonNode form = text(owner, "ok");
        assertThat(step(form)).isEqualTo("NERD_FORM_SENT");
        assertThat(said(form)).contains("NIN NUMBER :").doesNotContain("/f/nerd/");
    }

    @Test
    void lagosOrAbujaAndMedicalYesCanBeTyped() throws Exception {
        startNysc(owner, "DIRECT_POSTING");
        text(owner, "Lagos or Abuja");
        JsonNode unclear = text(owner, "ok"); // agrees to nothing: the question was whether they are a doctor
        assertThat(step(unclear)).isEqualTo("NYSC_MEDICAL");
        assertThat(said(text(owner, "yes"))).contains("medical professional").contains("₦170,000");
    }

    @Test
    void aPpaStateCanBeTyped() throws Exception {
        startNysc(owner, "INCAMP_PPA_POSTING");
        assertThat(said(text(owner, "abuja"))).contains("₦40,000");

        startNysc(owner, "INCAMP_PPA_POSTING");
        JsonNode notCovered = text(owner, "Kano");
        assertThat(step(notCovered)).isEqualTo("NYSC_LOCATION");
        assertThat(said(notCovered)).contains("didn't get that");
    }

    @Test
    void noToAQuoteGoesBackToTheMenu() throws Exception {
        startNysc(owner, "DIRECT_POSTING");
        tap(owner, "loc_lagos_abuja");
        tap(owner, "med_no");
        JsonNode menu = text(owner, "no");
        assertThat(step(menu)).isEqualTo("CHOOSE_LINE");
        assertThat(menu.get("order").isNull()).isTrue();
    }

    @Test
    void yesToTalkingToSomeoneHandsOver() throws Exception {
        startNysc(owner, "INCAMP_REDEPLOYMENT");
        tap(owner, "loc_lagos_abuja");
        assertThat(step(text(owner, "yes"))).isEqualTo("NOT_OFFERED");
        assertThat(text(owner, "yes").get("state").get("handedOff").asBoolean()).isTrue();
    }

    @Test
    void theHandOffUsesRitaRocksWording() throws Exception {
        reset(owner);
        text(owner, "hi");
        assertThat(said(text(owner, "agent")).trim()).isEqualTo(
                "This is noted!\n\nA member of our team will reply to you here shortly.\n\nThank you.");
    }
}
