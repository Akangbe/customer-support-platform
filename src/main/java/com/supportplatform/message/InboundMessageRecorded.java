package com.supportplatform.message;

import java.util.UUID;

/**
 * A customer's WhatsApp message has been stored. Published by the inbound
 * webhook processor once per new message, for listeners that act on what
 * the customer said (the ordering bot, docs/ritarock-bot.md).
 *
 * @param kind          TEXT for typed text, REPLY for a button or list tap, IMAGE or OTHER_MEDIA for a file
 * @param text          the typed text, or the title of the tapped button or row; empty for media without a caption
 * @param replyId       the tapped button's or row's id, for REPLY only
 * @param attachmentId  the stored file, for IMAGE and OTHER_MEDIA only
 */
public record InboundMessageRecorded(UUID tenantId, UUID conversationId, UUID customerId, UUID messageId,
                                     Kind kind, String text, String replyId, UUID attachmentId) {

    public enum Kind { TEXT, REPLY, IMAGE, OTHER_MEDIA }
}
