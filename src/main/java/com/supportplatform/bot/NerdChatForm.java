package com.supportplatform.bot;

import java.util.List;

/**
 * The NERD form as a WhatsApp message: the customer copies it, fills it in
 * and sends it back in the chat, with their documents. The words are
 * RitaRock's own. Staff read the answers in the chat; the bot only checks
 * that a filled form came.
 *
 * <p>The frontend's test-data mode has a copy (src/mocks/nerd-chat-form.ts). Keep the two in step.
 */
final class NerdChatForm {

    static final String TEXT = """
            NERD REGISTRATION

            FULL TIME NERD REGISTRATION ONLY AND NOT MORE THAN 30 YEARS

            Kindly copy and paste before filling and fill to the best of your knowledge. Use title case. Do not use CAPITAL LETTERS ( Zainab Umar - Good. ZAINAB UMAR - bad. zainab umar - bad) No Error

            PERSONAL INFORMATION
            TITLE : Miss
            FIRST NAME :
            MIDDLE NAME :
            SURNAME :
            SEX :
            DATE OF BIRTH :
            MARITAL STATUS :
            NIN NUMBER :

            CONTACT INFORMATION
            NATIONALITY :
            STATE OF ORIGIN :
            LGA :
            RESIDENTIAL ADDRESS :
            TOWN/CITY :
            EMAIL ADDRESS :
            PHONE NUMBER :

            NEXT OF KIN
            NAME :
            PHONE NUMBER :
            EMAIL ADDRESS :

            ACADEMIC DATA
            INSTITUTION NAME :
            FACULTY :
            DEPARTMENT :
            PROGRAMME CATEGORY :
            UNDERGRADUATE
            PROGRAMME TYPE :
            MATRICULATION NUMBER :
            COURSE OF STUDY :

            SUPERVISOR
            TITLE : Mr.
            FIRST NAME :
            MIDDLE NAME :
            SURNAME :
            PHONE NUMBER :
            EMAIL :

            HOD
            TITLE :
            FIRST NAME :
            MIDDLE NAME :
            SURNAME :
            PHONE NUMBER :
            EMAIL :

            DOCUMENTS TO SHARE
            1. WHITE BACKGROUND PASSPORT
            2. NIN PICTURE or INTERNATIONAL PASSPORT or VOTERS CARD
            3. SIGNED CERTIFICATION PAGE (The page in your project that your supervisor signed)
            4. SOFT COPY PDF OR MS WORD OF PROJECT
            5. AUTHORIZATION LETTER : E.g, statement of result or notification of result or BSc Certificate or student copy transcript

            (BE INFORMED IF YOUR DOCUMENTS TO SHARE ISN'T COMPLETE DO NOT SHARE INCOMPLETE DETAIL IT WILL TAKE DAYS OR WEEKS BEFORE YOUR JOB CAN BE COMPLETED) Normal time for completion is 72hrs.""";

    private static final List<String> LABELS = List.of("first name", "surname", "date of birth", "marital status",
            "nin number", "state of origin", "next of kin", "matriculation number", "course of study", "supervisor");
    private static final int ENOUGH_LABELS = 4;
    /** More than the empty form's own digits; a NIN and one phone number already make 22. */
    private static final int ENOUGH_DIGITS = 20;

    private NerdChatForm() {
    }

    /** The form with answers in it: its labels are there, and the numbers it asks for. The empty form sent back is not. */
    static boolean isFilled(String text) {
        String words = " " + TypedReply.normalise(text) + " ";
        return LABELS.stream().filter(label -> words.contains(" " + label + " ")).count() >= ENOUGH_LABELS
                && words.chars().filter(Character::isDigit).count() >= ENOUGH_DIGITS;
    }
}
