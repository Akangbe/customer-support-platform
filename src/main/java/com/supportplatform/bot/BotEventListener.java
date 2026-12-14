package com.supportplatform.bot;

import com.supportplatform.conversation.ConversationAssignedEvent;
import com.supportplatform.conversation.ConversationClosedEvent;
import com.supportplatform.message.InboundMessageRecorded;
import com.supportplatform.order.FormSubmittedEvent;
import com.supportplatform.order.OrderPaymentDecidedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Connects the bot to the rest of the app without the rest of the app
 * knowing about the bot.
 *
 * <p>Customer messages are handled after their own transaction commits,
 * in a new one: a bug in the bot can lose a bot reply, never the
 * customer's message. Staff decisions and form submissions are handled in
 * the same transaction as the change, so the customer's message is
 * queued exactly when the change is saved.
 */
@Component
public class BotEventListener {

    private static final Logger log = LoggerFactory.getLogger(BotEventListener.class);

    private final BotService botService;

    public BotEventListener(BotService botService) {
        this.botService = botService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onInbound(InboundMessageRecorded event) {
        try {
            botService.handleInNewTransaction(BotInput.from(event));
        } catch (Exception e) {
            log.error("Bot failed on message {} in conversation {}", event.messageId(), event.conversationId(), e);
        }
    }

    /** After the claim is saved, and on its own: a fault here must not undo it. */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAssigned(ConversationAssignedEvent event) {
        try {
            botService.personTookChat(event.tenantId(), event.conversationId());
        } catch (Exception e) {
            log.error("Could not note that a person took conversation {}", event.conversationId(), e);
        }
    }

    @EventListener
    public void onPaymentDecided(OrderPaymentDecidedEvent event) {
        botService.paymentDecided(event.tenantId(), event.orderId(), event.confirmed(), event.rejectReason());
    }

    @EventListener
    public void onFormSubmitted(FormSubmittedEvent event) {
        botService.formSubmitted(event.tenantId(), event.orderId());
    }

    @EventListener
    public void onConversationClosed(ConversationClosedEvent event) {
        botService.forget(event.tenantId(), event.conversationId());
    }
}
