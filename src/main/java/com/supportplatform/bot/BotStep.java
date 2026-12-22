package com.supportplatform.bot;

/** Where the bot is in a chat. docs/ritarock-bot.md draws the full flow. */
public enum BotStep {
    START,
    CHOOSE_LINE,
    NYSC_SERVICE,
    NYSC_LOCATION,
    NYSC_STATE_TEXT,
    NYSC_MEDICAL,
    /** A choice RitaRock does not offer (medical professional + redeployment); offers a person. */
    NOT_OFFERED,
    QUOTE,
    /** The NYSC form link is out; the bot waits for the form. */
    NYSC_FORM_SENT,
    /** Retired: chat questions the form replaced. Kept because chats saved at these steps must still load. */
    DETAILS_NAME,
    DETAILS_PHONE,
    DETAILS_EMAIL,
    DETAILS_TEXT,
    NERD_QUOTE,
    /** The NERD form is out as a chat message; the bot waits for the details and documents in the chat. */
    NERD_FORM_SENT,
    AWAITING_PAYMENT,
    PAYMENT_TO_CHECK,
    DONE,
    /** The bot passed the chat to a person. The customer can call it back (docs/ritarock-bot.md). */
    HANDED_OFF
}
