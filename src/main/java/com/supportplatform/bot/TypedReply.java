package com.supportplatform.bot;

import com.supportplatform.order.ServiceCode;

import java.util.EnumSet;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Recognises what customers type instead of tapping: "yes", "NYSC",
 * "direct posting". Fixed word lists, no guessing: anything unclear is not
 * recognised, and the bot asks again.
 *
 * <p>The frontend's test-data mode has a copy (src/mocks/typed-reply.ts). Keep the two in step.
 */
final class TypedReply {

    private static final Set<String> YES = Set.of("yes", "y", "ye", "yea", "yeah", "yep", "yup", "yh", "yes i am",
            "yes please", "yes pls", "yes sir", "yes ma");
    /** Agreement to an offer. Not an answer to "are you a medical professional?", where "ok" says nothing. */
    private static final Set<String> GO_AHEAD = Set.of("ok", "okay", "sure", "continue", "proceed", "go ahead",
            "yes continue", "yes go ahead", "yes proceed", "ready", "im ready", "i am ready", "yes im ready",
            "yes i am ready", "get the form", "send the form");
    private static final Set<String> NO = Set.of("no", "n", "nope", "nah", "no please", "no thanks", "no thank you",
            "no sir", "no ma", "no im not", "no i am not", "im not", "i am not");
    /** "Hi", "Good morning sir", "Dear RitaRock": a word from here, with only fillers and the business's name around it. */
    private static final Set<String> GREETING_WORDS = Set.of("hi", "hii", "hiii", "hy", "hello", "helo", "hallo", "hey", "hay",
            "dear", "greetings", "good", "gud", "morning", "afternoon", "evening", "day");
    private static final Set<String> GREETING_FILLERS = Set.of("sir", "ma", "maam", "madam", "there", "please", "pls",
            "team", "everyone", "to", "you", "once", "more", "again");
    private static final Set<String> THANKS = Set.of("ok", "okay", "k", "kk", "alright", "noted", "thanks", "thank you", "thank u",
            "thanks a lot", "thank you so much", "thank you very much", "thanks so much", "ok thanks", "ok thank you",
            "okay thanks", "okay thank you", "alright thanks", "alright thank you", "thanks sir", "thanks ma",
            "thank you sir", "thank you ma", "ok sir", "ok ma", "bye", "god bless", "god bless you");
    /** "I've sent everything": the end of the NERD details and documents. */
    private static final Set<String> ALL_SENT = Set.of("done", "am done", "im done", "i am done", "i have done it", "finished",
            "im finished", "i have finished", "sent", "all sent", "i have sent", "ive sent", "i have sent it", "ive sent it",
            "i have sent them", "ive sent them", "i have sent all", "ive sent all", "sent everything", "i have sent everything",
            "ive sent everything", "that is all", "thats all", "complete", "completed", "done sir", "done ma");
    private static final Set<String> LAGOS_OR_ABUJA = Set.of("lagos or abuja", "lagos abuja", "abuja or lagos");
    private static final Set<String> ANOTHER_STATE = Set.of("another state", "other state", "other states", "another", "other");

    private TypedReply() {
    }

    /** Lower case, punctuation dropped, single spaces: "Yes, continue!" → "yes continue", "I'm" → "im". */
    static String normalise(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("['’]", "")
                .replaceAll("[^\\p{L}\\p{N}]+", " ").trim();
    }

    static boolean isYes(String text) {
        return YES.contains(normalise(text));
    }

    static boolean isGoAhead(String text) {
        return isYes(text) || GO_AHEAD.contains(normalise(text));
    }

    static boolean isNo(String text) {
        return NO.contains(normalise(text));
    }

    static boolean isLagosOrAbuja(String text) {
        return LAGOS_OR_ABUJA.contains(normalise(text));
    }

    static boolean isAnotherState(String text) {
        return ANOTHER_STATE.contains(normalise(text));
    }

    /** Nothing but a greeting. A greeting with a question in it ("Hi, any update?") is not one. */
    static boolean isGreeting(String text, String businessName) {
        String[] words = normalise(text).split(" ");
        String name = normalise(businessName).replace(" ", "");
        boolean greets = false;
        for (String word : words) {
            boolean partOfName = word.length() >= 4 && name.contains(word);
            if (GREETING_WORDS.contains(word)) {
                greets = true;
            } else if (!partOfName && !GREETING_FILLERS.contains(word)) {
                return false;
            }
        }
        return greets;
    }

    /** "Ok", "Thank you sir": needs no answer, and no question asked again. */
    static boolean isThanks(String text) {
        return THANKS.contains(normalise(text));
    }

    static boolean isAllSent(String text) {
        return ALL_SENT.contains(normalise(text));
    }

    /** The text names NYSC and not NERD; "NYSC or NERD?" is still asked about. */
    static boolean isNysc(String text) {
        return hasWord(text, "nysc") && !hasWord(text, "nerd");
    }

    static boolean isNerd(String text) {
        return hasWord(text, "nerd") && !hasWord(text, "nysc");
    }

    /**
     * A service named inside an opening message, such as "I need direct
     * posting to Lagos". Stricter than {@link #service}, which reads the answer
     * to "Which service?": "please direct me to your office" is not an order.
     */
    static Optional<ServiceCode> serviceInSentence(String text) {
        String letters = normalise(text).replace(" ", "");
        boolean named = letters.contains("directposting") || letters.contains("redeploy") || letters.contains("relocat")
                || letters.contains("medicalfitness") || hasWord(text, "ppa");
        return named && !hasWord(text, "nerd") ? service(text) : Optional.empty();
    }

    private static boolean hasWord(String text, String word) {
        return (" " + normalise(text) + " ").contains(" " + word + " ");
    }

    /**
     * "Direct posting", "out-camp", "PPA"… → the service. Empty when none
     * or more than one fits: "redeployment" alone does not say which camp,
     * and "in camp" alone could be redeployment or PPA.
     */
    static Optional<ServiceCode> service(String text) {
        String letters = normalise(text).replace(" ", "");
        Set<ServiceCode> found = EnumSet.noneOf(ServiceCode.class);
        if (letters.contains("direct")) {
            found.add(ServiceCode.DIRECT_POSTING);
        }
        if (hasWord(text, "ppa")) {
            found.add(ServiceCode.INCAMP_PPA_POSTING);
        }
        if (letters.contains("incamp") && letters.contains("redeploy")) {
            found.add(ServiceCode.INCAMP_REDEPLOYMENT);
        }
        if (letters.contains("outcamp") || letters.contains("outofcamp")) {
            found.add(ServiceCode.OUTCAMP_REDEPLOYMENT);
        }
        if (letters.contains("relocat")) {
            found.add(ServiceCode.RELOCATION);
        }
        if (letters.contains("medical") || letters.contains("fitness")) {
            found.add(ServiceCode.MEDICAL_FITNESS);
        }
        return found.size() == 1 ? Optional.of(found.iterator().next()) : Optional.empty();
    }
}
