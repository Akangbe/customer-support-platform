package com.supportplatform.bot;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Which first messages start the bot on a shared number (BotService.mentions). */
class TriggerMatchTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Hi RitaRock                     | RitaRock | true",
            "hi ritarock                     | RitaRock | true",
            "Hello Rita Rock, I need help    | RitaRock | true",
            "RITAROCK!                       | RitaRock | true",
            "rita-rock                       | RitaRock | true",
            "Hi                              | RitaRock | false",
            "Rita                            | RitaRock | false",
            "I did not get my code           | RitaRock | false",
            "''                              | RitaRock | false",
            "Hi RitaRock                     | '!!'     | false",
    })
    void aChatStartsOnlyWhenItMentionsTheTrigger(String text, String trigger, boolean starts) {
        assertThat(BotService.mentions(text, trigger)).isEqualTo(starts);
    }
}
