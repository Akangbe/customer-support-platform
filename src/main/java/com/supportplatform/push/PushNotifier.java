package com.supportplatform.push;

import com.supportplatform.bot.BotService;
import com.supportplatform.conversation.Conversation;
import com.supportplatform.conversation.ConversationRepository;
import com.supportplatform.customer.Customer;
import com.supportplatform.customer.CustomerRepository;
import com.supportplatform.customer.SimulatorCustomer;
import com.supportplatform.message.Message;
import com.supportplatform.message.MessageRepository;
import com.supportplatform.order.CustomerOrder;
import com.supportplatform.order.OrderService;
import com.supportplatform.user.User;
import com.supportplatform.user.UserRepository;
import com.supportplatform.user.UserRole;
import com.supportplatform.user.UserStatus;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * Decides who hears about what, and in which words. Every lookup is by tenant,
 * and only active staff of that tenant are ever considered.
 */
@Service
public class PushNotifier {

    private static final Set<UserRole> STAFF = Set.of(UserRole.OWNER, UserRole.ADMIN, UserRole.MANAGER, UserRole.AGENT);
    private static final int MAX_NAME_LENGTH = 24;
    private static final String NAMELESS = "a customer";

    private final PushNotificationService push;
    private final PushPreferenceRepository preferences;
    private final UserRepository userRepository;
    private final ConversationRepository conversationRepository;
    private final CustomerRepository customerRepository;
    private final MessageRepository messageRepository;
    private final OrderService orderService;
    private final BotService botService;

    public PushNotifier(PushNotificationService push, PushPreferenceRepository preferences, UserRepository userRepository,
                        ConversationRepository conversationRepository, CustomerRepository customerRepository,
                        MessageRepository messageRepository, OrderService orderService, BotService botService) {
        this.push = push;
        this.preferences = preferences;
        this.userRepository = userRepository;
        this.conversationRepository = conversationRepository;
        this.customerRepository = customerRepository;
        this.messageRepository = messageRepository;
        this.orderService = orderService;
        this.botService = botService;
    }

    void customerWrote(UUID tenantId, UUID conversationId, UUID messageId) {
        Message message = messageRepository.findByIdAndTenantId(messageId, tenantId).orElse(null);
        Conversation conversation = conversationRepository.findByIdAndTenantId(conversationId, tenantId).orElse(null);
        if (message == null || conversation == null) {
            return;
        }
        String title = "New message from " + customerName(tenantId, conversation.getCustomerId());
        List<User> staff = activeStaff(tenantId);
        User assignee = find(staff, conversation.getAssignedAgentId());
        if (assignee != null) {
            send(tenantId, List.of(assignee), PushChoices::assignedMessages,
                    PushMessage.chat(title, "In a chat assigned to you.", conversationId));
            return;
        }
        BotService.Standing bot = botService.standingOn(tenantId, conversationId);
        // A customer who asked for a person and is still waiting is heard even if the bot answers
        // them meanwhile. A tap on one of its buttons is for the bot alone.
        boolean forStaff = bot.personAwaited() && message.getReplyId() == null;
        if (conversation.getAssignedAgentId() == null && bot.answering() && !forStaff) {
            return;
        }
        // This very message made the bot hand over: people told about that need not hear twice.
        boolean causedHandOff = isBefore(message.getCreatedAt(), bot.handedOffAt());
        send(tenantId, staff, choices -> choices.unassignedMessages() && !(causedHandOff && choices.botHandoff()),
                PushMessage.chat(title, "Nobody has taken this chat yet.", conversationId));
    }

    void chatAssigned(UUID tenantId, UUID conversationId, UUID assigneeId) {
        conversationRepository.findByIdAndTenantId(conversationId, tenantId)
                // Reassigned again while this waited in the queue.
                .filter(conversation -> assigneeId.equals(conversation.getAssignedAgentId()))
                .ifPresent(conversation -> {
                    User assignee = find(activeStaff(tenantId), assigneeId);
                    if (assignee != null) {
                        send(tenantId, List.of(assignee), PushChoices::chatAssigned, PushMessage.chat("A chat was assigned to you",
                                "With " + customerName(tenantId, conversation.getCustomerId()) + ".", conversationId));
                    }
                });
    }

    void botHandedOff(UUID tenantId, UUID conversationId) {
        conversationRepository.findByIdAndTenantId(conversationId, tenantId)
                .filter(conversation -> !isSimulator(tenantId, conversation.getCustomerId()))
                .ifPresent(conversation -> send(tenantId, oneOrAll(tenantId, conversation.getAssignedAgentId()),
                        PushChoices::botHandoff, PushMessage.chat("A chat needs a person",
                                "The bot passed on " + customerName(tenantId, conversation.getCustomerId()) + ".", conversationId)));
    }

    void paymentReceived(UUID tenantId, UUID orderId) {
        CustomerOrder order = orderService.getEntity(tenantId, orderId);
        if (isSimulator(tenantId, order.getCustomerId())) {
            return;
        }
        send(tenantId, oneOrAll(tenantId, order.getAssignedUserId()), PushChoices::paymentReceived, PushMessage.order(
                "Payment screenshot to check", order.getRef() + ", from " + customerName(tenantId, order.getCustomerId()) + ".", orderId));
    }

    private void send(UUID tenantId, List<User> people, Predicate<PushChoices> wants, PushMessage message) {
        List<UUID> ids = people.stream().map(User::getId).toList();
        Map<UUID, PushChoices> chosen = new HashMap<>();
        preferences.findAllById(ids).forEach(p -> chosen.put(p.getUserId(), p.choices()));
        push.sendTo(tenantId, ids.stream().filter(id -> wants.test(chosen.getOrDefault(id, PushChoices.ALL_ON))).toList(), message);
    }

    /** The person it is assigned to, or everyone if that is nobody or someone who no longer works here. */
    private List<User> oneOrAll(UUID tenantId, UUID assigneeId) {
        List<User> staff = activeStaff(tenantId);
        User assignee = find(staff, assigneeId);
        return assignee == null ? staff : List.of(assignee);
    }

    private List<User> activeStaff(UUID tenantId) {
        return new ArrayList<>(userRepository.findAllByTenantIdAndRoleInAndStatus(tenantId, STAFF, UserStatus.ACTIVE));
    }

    private static User find(List<User> people, UUID id) {
        return people.stream().filter(user -> user.getId().equals(id)).findFirst().orElse(null);
    }

    private static boolean isBefore(Instant message, Instant handOff) {
        return handOff != null && !message.isAfter(handOff);
    }

    private boolean isSimulator(UUID tenantId, UUID customerId) {
        return customerRepository.findByIdAndTenantId(customerId, tenantId)
                .map(customer -> SimulatorCustomer.is(customer.getPhone())).orElse(false);
    }

    private String customerName(UUID tenantId, UUID customerId) {
        return customerRepository.findByIdAndTenantId(customerId, tenantId).map(Customer::getName)
                .map(PushNotifier::firstName).orElse(NAMELESS);
    }

    /**
     * The first word of the name the customer chose on WhatsApp. People can put
     * anything there, so a phone number, email or link is not repeated.
     */
    static String firstName(String name) {
        String first = name.strip().split("\\s+")[0].replaceAll("[\\p{Cntrl}\\p{Cf}]", "");
        boolean personal = first.chars().filter(Character::isDigit).count() >= 4 || first.contains("@") || first.contains("/");
        if (first.isEmpty() || personal || first.codePoints().noneMatch(Character::isLetter)) {
            return NAMELESS;
        }
        return first.codePointCount(0, first.length()) <= MAX_NAME_LENGTH ? first
                : first.substring(0, first.offsetByCodePoints(0, MAX_NAME_LENGTH)) + "…";
    }
}
