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

    /** The text names NYSC and not NERD; "NYSC or NERD?" is still asked about. */
    static boolean isNysc(String text) {
        return hasWord(text, "nysc") && !hasWord(text, "nerd");
    }

    static boolean isNerd(String text) {
        return hasWord(text, "nerd") && !hasWord(text, "nysc");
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
