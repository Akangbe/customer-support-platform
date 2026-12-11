package com.supportplatform.message;

import java.util.List;

/**
 * Reply buttons or a list sent with a message (WhatsApp "interactive"
 * messages). Exactly one of {@code buttons} and {@code list} is set. Stored
 * on the message as JSON so the dispatcher can send it and the simulator
 * can show it.
 *
 * <p>The limits are WhatsApp's own: a message with more buttons, more rows
 * or longer titles is refused by Meta, so it is refused here instead, where
 * the mistake is a programming error rather than a lost customer reply.
 */
public record InteractiveContent(List<Button> buttons, ListMessage list) {

    public static final int MAX_BUTTONS = 3;
    public static final int MAX_BUTTON_TITLE = 20;
    public static final int MAX_ROWS = 10;
    public static final int MAX_ROW_TITLE = 24;
    public static final int MAX_ROW_DESCRIPTION = 72;
    public static final int MAX_LIST_BUTTON_LABEL = 20;
    public static final int MAX_SECTION_TITLE = 24;
    public static final int MAX_ID = 200;
    /** The body of an interactive message; a plain text message may be longer. */
    public static final int MAX_BODY = 1024;

    public InteractiveContent {
        if ((buttons == null) == (list == null)) {
            throw new IllegalArgumentException("Interactive content needs either buttons or a list, not both");
        }
        if (buttons != null) {
            if (buttons.isEmpty() || buttons.size() > MAX_BUTTONS) {
                throw new IllegalArgumentException("WhatsApp allows 1 to " + MAX_BUTTONS + " reply buttons");
            }
            buttons = List.copyOf(buttons);
        }
    }

    public static InteractiveContent ofButtons(List<Button> buttons) {
        return new InteractiveContent(buttons, null);
    }

    public static InteractiveContent ofList(String buttonLabel, List<Section> sections) {
        return new InteractiveContent(null, new ListMessage(buttonLabel, sections));
    }

    public record Button(String id, String title) {
        public Button {
            requireLength("button id", id, MAX_ID);
            requireLength("button title", title, MAX_BUTTON_TITLE);
        }
    }

    public record ListMessage(String buttonLabel, List<Section> sections) {
        public ListMessage {
            requireLength("list button label", buttonLabel, MAX_LIST_BUTTON_LABEL);
            if (sections == null || sections.isEmpty()) {
                throw new IllegalArgumentException("A list needs at least one section");
            }
            int rows = sections.stream().mapToInt(s -> s.rows().size()).sum();
            if (rows == 0 || rows > MAX_ROWS) {
                throw new IllegalArgumentException("WhatsApp allows 1 to " + MAX_ROWS + " list rows in total");
            }
            sections = List.copyOf(sections);
        }
    }

    public record Section(String title, List<Row> rows) {
        public Section {
            requireLength("section title", title, MAX_SECTION_TITLE);
            rows = rows == null ? List.of() : List.copyOf(rows);
        }
    }

    public record Row(String id, String title, String description) {
        public Row {
            requireLength("row id", id, MAX_ID);
            requireLength("row title", title, MAX_ROW_TITLE);
            if (description != null && description.length() > MAX_ROW_DESCRIPTION) {
                throw new IllegalArgumentException("Row description longer than " + MAX_ROW_DESCRIPTION + ": " + description);
            }
        }
    }

    private static void requireLength(String what, String value, int max) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Missing " + what);
        }
        if (value.length() > max) {
            throw new IllegalArgumentException(what + " longer than " + max + " characters: " + value);
        }
    }
}
