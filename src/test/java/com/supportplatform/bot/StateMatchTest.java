package com.supportplatform.bot;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** What a customer types for "Another state", and the state it means. */
class StateMatchTest {

    @ParameterizedTest(name = "\"{0}\" → {1}")
    @CsvSource(delimiter = '|', value = {
            "Kaduna|Kaduna", "kaduna state|Kaduna", "  KANO  |Kano", "akwa ibom|Akwa Ibom", "Akwa  Ibom State|Akwa Ibom",
            "abuja|FCT (Abuja)", "FCT|FCT (Abuja)", "f.c.t|FCT (Abuja)", "Cross River|Cross River",
            "Narnia|", "Lagos Island|", "''|"})
    void typedStatesAreMatched(String typed, String expected) {
        assertThat(BotService.matchState(typed).orElse(null)).isEqualTo(expected);
    }
}
