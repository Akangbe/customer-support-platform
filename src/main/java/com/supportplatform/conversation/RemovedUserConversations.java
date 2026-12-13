package com.supportplatform.conversation;

import com.supportplatform.user.UserRemovedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Puts a removed person's conversations back in the queue. Closed ones keep their history. */
@Component
class RemovedUserConversations {

    private final ConversationRepository conversationRepository;
    private final ApplicationEventPublisher eventPublisher;

    RemovedUserConversations(ConversationRepository conversationRepository, ApplicationEventPublisher eventPublisher) {
        this.conversationRepository = conversationRepository;
        this.eventPublisher = eventPublisher;
    }

    @EventListener
    void onUserRemoved(UserRemovedEvent event) {
        for (Conversation conversation : conversationRepository.findAllByTenantIdAndAssignedAgentIdAndStatus(
                event.tenantId(), event.userId(), ConversationStatus.ASSIGNED)) {
            conversation.unassign();
            eventPublisher.publishEvent(new ConversationChangedEvent(event.tenantId(), conversation.getId()));
        }
    }
}
