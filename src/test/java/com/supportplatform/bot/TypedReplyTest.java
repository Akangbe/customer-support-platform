package com.supportplatform.bot;

import com.supportplatform.order.ServiceCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class TypedReplyTest {

    @ParameterizedTest
    @ValueSource(strings = {"yes", "YES", " Yes. ", "yeah", "Yep!", "yes please", "Y"})
    void yesInTheWaysPeopleTypeIt(String text) {
        assertThat(TypedReply.isYes(text)).isTrue();
        assertThat(TypedReply.isGoAhead(text)).isTrue();
        assertThat(TypedReply.isNo(text)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ok", "Okay", "Yes, continue", "go ahead", "I’m ready", "Get the form"})
    void agreementIsNotAYesToAQuestionOfFact(String text) {
        assertThat(TypedReply.isGoAhead(text)).isTrue();
        assertThat(TypedReply.isYes(text)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"no problem", "yes but how much is Lagos?", "not yet", "", "yesterday", "I know"})
    void anythingElseIsNeitherYesNorNo(String text) {
        assertThat(TypedReply.isGoAhead(text)).isFalse();
        assertThat(TypedReply.isNo(text)).isFalse();
    }

    @Test
    void noInTheWaysPeopleTypeIt() {
        assertThat(new String[]{"no", "No.", "nope", "No, I'm not", "no thanks"}).allMatch(TypedReply::isNo);
    }

    @Test
    void nyscAndNerdAreRecognisedInASentenceButNotBothAtOnce() {
        assertThat(TypedReply.isNysc("NYSC")).isTrue();
        assertThat(TypedReply.isNysc("Hi, I want nysc services please")).isTrue();
        assertThat(TypedReply.isNerd("nerd registration")).isTrue();
        assertThat(TypedReply.isNysc("NYSC or NERD?")).isFalse();
        assertThat(TypedReply.isNerd("NYSC or NERD?")).isFalse();
        assertThat(TypedReply.isNerd("nerdy")).isFalse();
    }

    @ParameterizedTest
    @CsvSource({
            "Direct posting, DIRECT_POSTING", "direct, DIRECT_POSTING",
            "in-camp redeployment, INCAMP_REDEPLOYMENT", "Incamp redeployment, INCAMP_REDEPLOYMENT",
            "out camp, OUTCAMP_REDEPLOYMENT", "Out-of-camp redeployment, OUTCAMP_REDEPLOYMENT",
            "PPA, INCAMP_PPA_POSTING", "in camp ppa posting, INCAMP_PPA_POSTING",
            "relocation, RELOCATION", "medical report, MEDICAL_FITNESS"})
    void servicesByName(String text, ServiceCode expected) {
        assertThat(TypedReply.service(text)).contains(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"redeployment", "in camp", "posting", "direct posting or PPA", "hello"})
    void anUnclearServiceIsAskedAgain(String text) {
        assertThat(TypedReply.service(text)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"hi", "Hi!", "HELLO", "Good morning sir", "good evening ma", "Dear Ritarock", "hi rita rock", "Hello there", "hey"})
    void greetings(String text) {
        assertThat(TypedReply.isGreeting(text, "RitaRock EduConsult")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ritarock", "Hi, any update?", "hi I want NYSC", "good price", "Lagos", "yes", "still there?", "thank you"})
    void whatIsNotJustAGreeting(String text) {
        assertThat(TypedReply.isGreeting(text, "RitaRock EduConsult")).isFalse();
    }

    @Test
    void theBusinessNameAloneIsNeverAGreeting() {
        assertThat(TypedReply.isGreeting("Lagos", "Lagos NYSC Desk")).isFalse();
        assertThat(TypedReply.isGreeting("NYSC", "Lagos NYSC Desk")).isFalse();
    }

    @Test
    void aServiceIsFoundInASentenceButNotInEverydayWords() {
        assertThat(TypedReply.serviceInSentence("Good day, I need direct posting to Lagos")).contains(ServiceCode.DIRECT_POSTING);
        assertThat(TypedReply.serviceInSentence("how much is out-camp redeployment?")).contains(ServiceCode.OUTCAMP_REDEPLOYMENT);
        assertThat(TypedReply.serviceInSentence("please direct me to your office")).isEmpty();
        assertThat(TypedReply.serviceInSentence("I am a medical doctor")).isEmpty();
        assertThat(TypedReply.serviceInSentence("redeployment")).isEmpty();
    }
}
