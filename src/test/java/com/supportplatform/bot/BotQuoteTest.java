package com.supportplatform.bot;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.mock.web.MockHttpSession;
import tools.jackson.databind.JsonNode;

import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** Every NYSC path quotes the price from the price table; the paths RitaRock does not price go to a person. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class BotQuoteTest extends AbstractBotIntegrationTest {

    private MockHttpSession owner;

    @BeforeAll
    void workspace() throws Exception {
        owner = ritarockWorkspace("quote");
    }

    /**
     * {@code location}: "LA" taps Lagos or Abuja; "type:X" taps Another
     * state and types X. {@code medical}: the answer to the medical question.
     */
    static Stream<Arguments> nyscPaths() {
        return Stream.of(
                Arguments.of("DIRECT_POSTING", "LA", false, 150_000),
                Arguments.of("DIRECT_POSTING", "type:Kaduna", false, 120_000),
                Arguments.of("DIRECT_POSTING", "type:kano state", false, 120_000),
                Arguments.of("DIRECT_POSTING", "type:Lagos", false, 150_000),
                Arguments.of("DIRECT_POSTING", "type:abuja", false, 150_000),
                Arguments.of("DIRECT_POSTING", "LA", true, 170_000),
                Arguments.of("DIRECT_POSTING", "type:Enugu", true, 170_000),
                Arguments.of("INCAMP_REDEPLOYMENT", "LA", false, 140_000),
                Arguments.of("INCAMP_REDEPLOYMENT", "type:Benue", false, 110_000),
                Arguments.of("OUTCAMP_REDEPLOYMENT", "LA", false, 160_000),
                Arguments.of("OUTCAMP_REDEPLOYMENT", "type:Akwa Ibom", false, 120_000));
    }

    @ParameterizedTest(name = "{0} {1} medical={2} → ₦{3}")
    @MethodSource("nyscPaths")
    void nyscPathsQuoteTheTablePrice(String service, String location, boolean medical, long naira) throws Exception {
        startNysc(owner, service);
        if (location.equals("LA")) {
            tap(owner, "loc_lagos_abuja");
        } else {
            tap(owner, "loc_other");
            text(owner, location.substring("type:".length()));
        }
        JsonNode quote = tap(owner, medical ? "med_yes" : "med_no");

        assertThat(step(quote)).isEqualTo("QUOTE");
        assertThat(quote.get("state").get("data").get("priceKobo").asLong()).isEqualTo(naira * 100);
        assertThat(said(quote)).contains(String.format("₦%,d", naira));
    }

    static Stream<Arguments> ppaStates() {
        return RITAROCK_PRICES.stream()
                .filter(p -> p.service().equals("INCAMP_PPA_POSTING"))
                .map(p -> Arguments.of(p.option(), p.naira()));
    }

    @ParameterizedTest(name = "PPA {0} → ₦{1}")
    @MethodSource("ppaStates")
    void ppaPostingQuotesTheStatePriceWithoutAMedicalQuestion(String state, long naira) throws Exception {
        JsonNode list = startNysc(owner, "INCAMP_PPA_POSTING");
        JsonNode quote = pick(owner, rowId(list, state));

        assertThat(step(quote)).isEqualTo("QUOTE");
        assertThat(quote.get("state").get("data").get("priceKobo").asLong()).isEqualTo(naira * 100);
    }

    @Test
    void aMistypedStateIsAskedAgainThenHandedOff() throws Exception {
        startNysc(owner, "DIRECT_POSTING");
        tap(owner, "loc_other");
        JsonNode once = text(owner, "Narnia");
        assertThat(step(once)).isEqualTo("NYSC_STATE_TEXT");
        assertThat(said(once)).contains("Nigerian state");

        JsonNode twice = text(owner, "Gondor");
        assertThat(twice.get("state").get("handedOff").asBoolean()).isTrue();
    }

    @Test
    void redeploymentForAMedicalProfessionalIsNotOfferedAndOffersAPerson() throws Exception {
        for (String service : new String[]{"INCAMP_REDEPLOYMENT", "OUTCAMP_REDEPLOYMENT"}) {
            startNysc(owner, service);
            tap(owner, "loc_lagos_abuja");
            JsonNode answer = tap(owner, "med_yes");

            assertThat(step(answer)).isEqualTo("NOT_OFFERED");
            assertThat(said(answer)).contains("don't offer");
            JsonNode buttons = answer.get("outbound").get(0).get("buttons");
            assertThat(buttons.get(0).get("id").asText()).isEqualTo("agent");
            assertThat(answer.get("order").isNull()).isTrue();

            JsonNode handedOff = tap(owner, "agent");
            assertThat(handedOff.get("state").get("handedOff").asBoolean()).isTrue();
        }
    }

    @Test
    void relocationAndMedicalFitnessGoToAPerson() throws Exception {
        // TODO(RitaRock): no prices yet; once there are, these become quotes.
        for (String service : new String[]{"RELOCATION", "MEDICAL_FITNESS"}) {
            JsonNode answer = startNysc(owner, service);

            assertThat(answer.get("state").get("handedOff").asBoolean()).isTrue();
            assertThat(said(answer)).contains("handled by our team");
            assertThat(answer.get("order").isNull()).isTrue();
        }
    }

    @Test
    void menuStartsAgainAndAgentHandsOffFromAnyStep() throws Exception {
        startNysc(owner, "DIRECT_POSTING");
        JsonNode menu = text(owner, "MENU");
        assertThat(step(menu)).isEqualTo("CHOOSE_LINE");

        JsonNode agent = text(owner, "agent");
        assertThat(agent.get("state").get("handedOff").asBoolean()).isTrue();
    }

    @Test
    void aSwitchedOffPriceIsNotOffered() throws Exception {
        MockHttpSession other = ritarockWorkspace("quote-off");
        JsonNode prices = objectMapper.readTree(mockMvc.perform(
                        org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/prices").session(other))
                .andReturn().getResponse().getContentAsString());
        JsonNode rivers = null;
        for (JsonNode p : prices) {
            if ("Rivers".equals(p.get("option").asText(null))) {
                rivers = p;
            }
        }
        assertThat(rivers).isNotNull();
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/v1/prices/" + rivers.get("id").asText()).session(other)
                        .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                        .content("""
                                {"service":"INCAMP_PPA_POSTING","option":"Rivers","isMedical":false,"priceKobo":5000000,"active":false,"sortOrder":140}
                                """))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk());

        JsonNode list = startNysc(other, "INCAMP_PPA_POSTING");
        assertThat(list.toString()).doesNotContain("Rivers").contains("Oyo");
    }
}
