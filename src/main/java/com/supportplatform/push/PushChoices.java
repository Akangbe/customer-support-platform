package com.supportplatform.push;

import jakarta.validation.constraints.NotNull;

/**
 * The notification switches, as stored and as sent over the API.
 *
 * @param assignedMessages   a customer writes in a chat assigned to me
 * @param unassignedMessages a customer writes in a chat nobody has
 * @param chatAssigned       someone gives me a chat
 * @param botHandoff         the bot passes a chat to a person
 * @param paymentReceived    a payment screenshot is waiting to be checked
 */
public record PushChoices(@NotNull Boolean assignedMessages, @NotNull Boolean unassignedMessages,
                          @NotNull Boolean chatAssigned, @NotNull Boolean botHandoff, @NotNull Boolean paymentReceived) {

    static final PushChoices ALL_ON = new PushChoices(true, true, true, true, true);
}
