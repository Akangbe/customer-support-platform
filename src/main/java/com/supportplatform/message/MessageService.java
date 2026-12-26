package com.supportplatform.message;

import com.supportplatform.conversation.Conversation;
import com.supportplatform.conversation.ConversationService;
import com.supportplatform.conversation.ConversationStatus;
import com.supportplatform.conversation.InvalidConversationStateException;
import com.supportplatform.storage.Attachment;
import com.supportplatform.storage.AttachmentService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/**
 * Message persistence and the 24-hour service-window rule
 * (message-domain.md). Tenant scoping flows through
 * {@link ConversationService#getWithinTenant}, the same 404-on-guess
 * protection every other tenant-owned resource uses. Every method that
 * creates or transitions a message publishes {@link MessageEvent} — a
 * plain Spring application event, so this service stays completely
 * unaware that WebSocket exists (realtime-domain.md §4).
 */
@Service
public class MessageService {

    private static final Logger log = LoggerFactory.getLogger(MessageService.class);
    /** Only for a failed status that carried no {@code errors} block — the caller normally supplies Meta's own text. */
    private static final String UNSPECIFIED_FAILURE = "WhatsApp reported delivery failure";
    private static final Duration SERVICE_WINDOW = Duration.ofHours(24);

    private final MessageRepository messageRepository;
    private final ConversationService conversationService;
    private final AttachmentService attachmentService;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;

    public MessageService(MessageRepository messageRepository, ConversationService conversationService,
                           AttachmentService attachmentService, ApplicationEventPublisher eventPublisher,
                           ObjectMapper objectMapper) {
        this.messageRepository = messageRepository;
        this.conversationService = conversationService;
        this.attachmentService = attachmentService;
        this.eventPublisher = eventPublisher;
        this.objectMapper = objectMapper;
    }

    /**
     * A message from the ordering bot (docs/ritarock-bot.md), queued like an
     * agent's reply. Unlike {@link #sendOutbound}, it never throws for a
     * closed conversation or a shut 24-hour window: the bot often runs
     * inside someone else's transaction (a staff member confirming a
     * payment), and an exception escaping a {@code @Transactional} method
     * here would mark that whole transaction rollback-only. It answers
     * empty instead, and the caller carries on.
     *
     * <p>Does not touch {@code last_responder_agent_id}: the bot is not an
     * agent, and replying must not erase which person last did.
     */
    @Transactional
    public Optional<Message> sendBotMessage(UUID tenantId, UUID conversationId, String body, InteractiveContent interactive) {
        Conversation conversation = conversationService.getWithinTenant(tenantId, conversationId);
        if (conversation.getStatus() == ConversationStatus.CLOSED) {
            log.info("Bot message to closed conversation {} not sent", conversationId);
            return Optional.empty();
        }
        if (!isWindowOpen(conversation)) {
            log.warn("Bot message to conversation {} not sent: outside the 24-hour window", conversationId);
            return Optional.empty();
        }
        if (interactive != null && body.length() > InteractiveContent.MAX_BODY) {
            throw new IllegalArgumentException("An interactive message body is limited to " + InteractiveContent.MAX_BODY + " characters");
        }
        String interactiveJson = interactive == null ? null : objectMapper.writeValueAsString(interactive);
        Message message = messageRepository.save(Message.outboundBot(tenantId, conversationId, body, interactiveJson));
        conversation.recordBotOutboundAt(Instant.now());
        publishEvent(tenantId, conversationId, message.getId());
        eventPublisher.publishEvent(new OutboundMessageQueued(tenantId, message.getId()));
        return Optional.of(message);
    }

    /** Reads back what {@link #sendBotMessage} stored, or {@code null} for a message without buttons or a list. */
    public InteractiveContent interactiveOf(Message message) {
        return message.getInteractive() == null ? null
                : objectMapper.readValue(message.getInteractive(), InteractiveContent.class);
    }

    /** The outbound messages of one conversation newer than {@code after}, oldest first — what the bot simulator shows. */
    @Transactional(readOnly = true)
    public List<Message> listOutboundSince(UUID tenantId, UUID conversationId, Instant after) {
        return messageRepository.findOutboundSince(tenantId, conversationId, after);
    }

    /** What the customer sent in one conversation after {@code after}, oldest first. */
    @Transactional(readOnly = true)
    public List<Message> listInboundSince(UUID tenantId, UUID conversationId, Instant after) {
        return messageRepository.findInboundSince(tenantId, conversationId, after);
    }

    @Transactional(readOnly = true)
    public boolean anyHasFile(List<Message> messages) {
        return !attachmentService.findByMessageIds(messages.stream().map(Message::getId).toList()).isEmpty();
    }

    @Transactional(readOnly = true)
    public Optional<Instant> lastStaffMessageAt(UUID tenantId, UUID conversationId) {
        return messageRepository.findLastStaffMessageAt(tenantId, conversationId);
    }

    /** An agent replying free-form. Persists PENDING and stops there — the outbound sender (whatsapp-domain.md §6) is what actually reaches WhatsApp. */
    @Transactional
    public Message sendOutbound(UUID tenantId, UUID conversationId, UUID senderUserId, String body) {
        return sendOutbound(tenantId, conversationId, senderUserId, body, null, null, List.of(), null);
    }

    /**
     * Same as {@link #sendOutbound(UUID, UUID, UUID, String)}, but allows a
     * template to unblock a send outside the 24h window (whatsapp-domain.md
     * §8) — the alternative to rejection that message-domain.md §3 promised.
     * A template may also be supplied inside the window; Meta allows that,
     * it just sends via template instead of free text.
     */
    @Transactional
    public Message sendOutbound(UUID tenantId, UUID conversationId, UUID senderUserId, String body,
                                 String templateName, String templateLanguageCode, List<String> templateParams) {
        return sendOutbound(tenantId, conversationId, senderUserId, body, templateName, templateLanguageCode, templateParams, null);
    }

    /**
     * Same as above, plus an optional {@code attachmentId} (storage-domain.md
     * §4) — WhatsApp allows a media message with no caption, so {@code body}
     * alone is no longer required; a request with neither body, template,
     * nor attachment is rejected.
     */
    @Transactional
    public Message sendOutbound(UUID tenantId, UUID conversationId, UUID senderUserId, String body,
                                 String templateName, String templateLanguageCode, List<String> templateParams,
                                 UUID attachmentId) {
        if (templateName != null && (templateLanguageCode == null || templateLanguageCode.isBlank())) {
            throw new ResponseStatusException(BAD_REQUEST, "templateLanguageCode is required when templateName is provided");
        }
        if (attachmentId == null && templateName == null && (body == null || body.isBlank())) {
            throw new ResponseStatusException(BAD_REQUEST, "A message needs a body, a template, or an attachment");
        }
        // body is NOT NULL at the DB level; a no-caption media send normalizes to "", matching the inbound convention (whatsapp-domain.md).
        String normalizedBody = body == null ? "" : body;

        Conversation conversation = conversationService.getWithinTenant(tenantId, conversationId);

        requireNotClosed(conversation);

        if (templateName == null) {
            requireOpenWindow(conversation);
        }

        Attachment attachment = attachmentId == null ? null : attachmentService.getWithinTenant(tenantId, attachmentId);
        if (attachment != null && attachment.getMessageId() != null) {
            throw new ResponseStatusException(CONFLICT, "This attachment is already linked to a message");
        }

        Message message = templateName != null
                ? Message.outboundTemplate(tenantId, conversationId, senderUserId, normalizedBody, templateName, templateLanguageCode, templateParams)
                : Message.outbound(tenantId, conversationId, senderUserId, normalizedBody);
        conversation.recordOutboundAt(Instant.now(), senderUserId);
        message = messageRepository.save(message);

        if (attachment != null) {
            attachment.linkToMessage(message.getId());
        }

        publishEvent(tenantId, conversationId, message.getId());
        eventPublisher.publishEvent(new OutboundMessageQueued(tenantId, message.getId()));
        return message;
    }

    /**
     * Sends a file from one chat to another. Only the file goes: the caption
     * it came with was written to us, not to the person receiving it. The
     * chat is checked first, so a refused forward copies nothing.
     */
    @Transactional
    public Message forwardAttachment(UUID tenantId, UUID conversationId, UUID senderUserId, UUID attachmentId) {
        Conversation conversation = conversationService.getWithinTenant(tenantId, conversationId);
        Attachment source = attachmentService.getWithinTenant(tenantId, attachmentId);
        requireNotClosed(conversation);
        requireOpenWindow(conversation);
        Attachment copy = attachmentService.copy(source);
        return sendOutbound(tenantId, conversationId, senderUserId, null, null, null, List.of(), copy.getId());
    }

    private static void requireNotClosed(Conversation conversation) {
        if (conversation.getStatus() == ConversationStatus.CLOSED) {
            throw new InvalidConversationStateException("Cannot send a message on a closed conversation; reopen it first");
        }
    }

    private void requireOpenWindow(Conversation conversation) {
        if (!isWindowOpen(conversation)) {
            throw new OutsideServiceWindowException(
                    "Outside the 24-hour customer-service window; a template message is required");
        }
    }

    /**
     * Idempotent on {@code (tenantId, waMessageId)} (ADR-012) — safe to
     * call more than once for the same Meta message id. Not reachable
     * over HTTP directly; the inbound event processor (whatsapp-domain.md
     * §4) is the caller.
     */
    @Transactional
    public Message recordInbound(UUID tenantId, UUID conversationId, String waMessageId, String body) {
        return recordInbound(tenantId, conversationId, waMessageId, body, null);
    }

    /** As above, for a tap on a reply button or list row: {@code replyId} is the id it carried. */
    @Transactional
    public Message recordInbound(UUID tenantId, UUID conversationId, String waMessageId, String body, String replyId) {
        return messageRepository.findByTenantIdAndWaMessageId(tenantId, waMessageId)
                .orElseGet(() -> insertInbound(tenantId, conversationId, waMessageId, body, replyId));
    }

    /**
     * Applies a WhatsApp status-webhook event (sent/delivered/read/failed)
     * to the outbound message it refers to (whatsapp-domain.md §7).
     *
     * <p>Returns whether the id matched a conversation message, rather than
     * logging "unrecognized" itself: notification-API sends live in
     * {@code notification_log}, not here, so a miss is not necessarily an
     * unknown id. The caller decides what an overall miss means.
     *
     * @param failureReason Meta's own reason for a {@code failed} status,
     *                      already flattened by the caller (the only place
     *                      the raw webhook shape is known, Rule 4);
     *                      {@code null} for every other status
     */
    @Transactional
    public boolean applyDeliveryStatus(UUID tenantId, String waMessageId, String metaStatus, String failureReason) {
        return messageRepository.findByTenantIdAndWaMessageId(tenantId, waMessageId).map(message -> {
            switch (metaStatus) {
                case "delivered" -> message.markDelivered();
                case "read" -> message.markRead();
                case "failed" -> message.markFailed(
                        failureReason == null || failureReason.isBlank() ? UNSPECIFIED_FAILURE : failureReason);
                case "sent" -> { /* already SENT when we dispatched it; nothing to do */ }
                default -> log.warn("Unrecognized WhatsApp status '{}' for message {}", metaStatus, waMessageId);
            }
            publishEvent(tenantId, message.getConversationId(), message.getId());
            return true;
        }).orElse(false);
    }

    /** A cheap existence check for the inbound media path (storage-domain.md §6) — lets the caller skip a download/upload entirely on a redelivered event, before recordInbound's own dedupe would otherwise run. */
    @Transactional(readOnly = true)
    public boolean existsByWaMessageId(UUID tenantId, String waMessageId) {
        return messageRepository.existsByTenantIdAndWaMessageId(tenantId, waMessageId);
    }

    @Transactional(readOnly = true)
    public Message getWithinTenant(UUID tenantId, UUID messageId) {
        return messageRepository.findByIdAndTenantId(messageId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Message not found"));
    }

    private Message insertInbound(UUID tenantId, UUID conversationId, String waMessageId, String body, String replyId) {
        Conversation conversation = conversationService.getWithinTenant(tenantId, conversationId);
        Message message = replyId == null
                ? Message.inbound(tenantId, conversationId, waMessageId, body)
                : Message.inboundReply(tenantId, conversationId, waMessageId, body, replyId);
        try {
            message = messageRepository.saveAndFlush(message);
        } catch (DataIntegrityViolationException raceLostToConcurrentDelivery) {
            return messageRepository.findByTenantIdAndWaMessageId(tenantId, waMessageId)
                    .orElseThrow(() -> raceLostToConcurrentDelivery);
        }
        conversation.recordInboundAt(Instant.now());
        publishEvent(tenantId, conversationId, message.getId());
        return message;
    }

    private void publishEvent(UUID tenantId, UUID conversationId, UUID messageId) {
        eventPublisher.publishEvent(new MessageEvent(tenantId, conversationId, messageId));
    }

    private boolean isWindowOpen(Conversation conversation) {
        Instant lastInboundAt = conversation.getLastInboundAt();
        return lastInboundAt != null && !lastInboundAt.isBefore(Instant.now().minus(SERVICE_WINDOW));
    }

    @Transactional(readOnly = true)
    public Page<Message> listForConversation(UUID tenantId, UUID conversationId, Pageable pageable) {
        conversationService.getWithinTenant(tenantId, conversationId); // 404s if the conversation isn't in this tenant
        return messageRepository.findAllByTenantIdAndConversationId(tenantId, conversationId, pageable);
    }
}
