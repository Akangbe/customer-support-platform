package com.supportplatform.push;

import com.supportplatform.auth.UserSessionsRevokedEvent;
import com.supportplatform.bot.BotHandedOffEvent;
import com.supportplatform.conversation.ConversationAssignedEvent;
import com.supportplatform.message.InboundMessageRecorded;
import com.supportplatform.order.PaymentReceivedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Turns things that happen into notifications. Each method only queues the
 * work, so the thread that raised the event (often the one WhatsApp worker
 * all tenants share) is never kept waiting.
 */
@Component
public class PushEventListener {

    private static final Logger log = LoggerFactory.getLogger(PushEventListener.class);

    private final PushNotificationService push;
    private final PushNotifier notifier;
    private final PushSubscriptionRepository subscriptions;

    public PushEventListener(PushNotificationService push, PushNotifier notifier, PushSubscriptionRepository subscriptions) {
        this.push = push;
        this.notifier = notifier;
        this.subscriptions = subscriptions;
    }

    /**
     * AFTER_COMPLETION runs once every AFTER_COMMIT listener is done, the bot's
     * included, so by then it is settled whether the bot took the message. It
     * also runs after a rollback; the notifier then finds no such message.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMPLETION)
    public void onInbound(InboundMessageRecorded event) {
        push.run(() -> notifier.customerWrote(event.tenantId(), event.conversationId(), event.messageId()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAssigned(ConversationAssignedEvent event) {
        if (!event.assigneeId().equals(event.actingUserId())) {
            push.run(() -> notifier.chatAssigned(event.tenantId(), event.conversationId(), event.assigneeId()));
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onBotHandedOff(BotHandedOffEvent event) {
        push.run(() -> notifier.botHandedOff(event.tenantId(), event.conversationId()));
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPaymentReceived(PaymentReceivedEvent event) {
        push.run(() -> notifier.paymentReceived(event.tenantId(), event.orderId()));
    }

    /** Disabled, role changed or password reset: their devices go quiet until they sign in and turn it on again. */
    @EventListener
    public void onSessionsRevoked(UserSessionsRevokedEvent event) {
        try {
            subscriptions.deleteAllOf(event.userId());
        } catch (RuntimeException e) {
            // The account change itself is done; don't report it as failed.
            log.warn("Could not remove the devices of user {}: {}", event.userId(), e.toString());
        }
    }
}
