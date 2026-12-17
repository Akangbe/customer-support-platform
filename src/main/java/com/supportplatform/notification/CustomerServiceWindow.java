package com.supportplatform.notification;

import com.supportplatform.conversation.ConversationRepository;
import com.supportplatform.customer.CustomerRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Is WhatsApp's 24-hour customer service window open for this recipient on
 * this tenant's number? Free-form text is only deliverable while it is.
 *
 * <p>The window opens with each message the customer sends us, which the
 * inbound webhook already stamps on the conversation ({@code last_inbound_at}).
 * The latest stamp across all the customer's conversations counts, so a
 * conversation closed by an agent still keeps the window open.
 *
 * <p>Treated as closed {@link #SAFETY_MARGIN} early: a send decided at
 * 23:59:59 could reach Meta after the window shut, and the text would be
 * rejected (131047). The caller's template is the fallback either way.
 */
@Component
public class CustomerServiceWindow {

    static final Duration WINDOW = Duration.ofHours(24);
    static final Duration SAFETY_MARGIN = Duration.ofMinutes(10);

    private final CustomerRepository customerRepository;
    private final ConversationRepository conversationRepository;

    public CustomerServiceWindow(CustomerRepository customerRepository,
                                  ConversationRepository conversationRepository) {
        this.customerRepository = customerRepository;
        this.conversationRepository = conversationRepository;
    }

    @Transactional(readOnly = true)
    public boolean isOpen(UUID tenantId, String recipient, Instant now) {
        return customerRepository.findByTenantIdAndPhone(tenantId, recipient.trim())
                .map(customer -> conversationRepository.findLatestInboundAt(tenantId, customer.getId()))
                .map(lastInbound -> lastInbound.isAfter(now.minus(WINDOW).plus(SAFETY_MARGIN)))
                .orElse(false);
    }
}
