package com.supportplatform.customer;

/**
 * The pretend customer the bot simulator talks as (docs/ritarock-bot.md).
 * +999 is not an assigned country calling code, so this can never be a
 * real person's number; the outbound dispatcher recognises it and records
 * the message as sent without calling WhatsApp.
 */
public final class SimulatorCustomer {

    public static final String PHONE = "+999000000001";
    public static final String NAME = "Simulator customer";

    private SimulatorCustomer() {
    }

    public static boolean is(String phone) {
        return PHONE.equals(phone);
    }
}
