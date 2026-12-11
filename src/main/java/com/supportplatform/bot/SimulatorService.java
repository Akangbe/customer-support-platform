package com.supportplatform.bot;

import com.supportplatform.conversation.Conversation;
import com.supportplatform.conversation.ConversationRepository;
import com.supportplatform.conversation.ConversationService;
import com.supportplatform.conversation.ConversationStatus;
import com.supportplatform.customer.Customer;
import com.supportplatform.customer.CustomerRepository;
import com.supportplatform.customer.CustomerService;
import com.supportplatform.customer.SimulatorCustomer;
import com.supportplatform.message.InboundMessageRecorded;
import com.supportplatform.message.InteractiveContent;
import com.supportplatform.message.Message;
import com.supportplatform.message.MessageService;
import com.supportplatform.order.CustomerOrder;
import com.supportplatform.order.OrderService;
import com.supportplatform.order.PublicFormService;
import com.supportplatform.order.dto.OrderSummaryResponse;
import com.supportplatform.storage.Attachment;
import com.supportplatform.storage.AttachmentService;
import com.supportplatform.user.UserRole;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

/**
 * The bot simulator (docs/ritarock-bot.md): an Owner or Admin chats with
 * the real bot as a pretend customer ({@link SimulatorCustomer}). It goes
 * through the same code as WhatsApp, except that messages to the pretend
 * number are marked sent without calling Meta, and the bot answers even
 * while the tenant has it turned off. Orders it makes are real orders in
 * the queue, so staff actions can be tried on them too.
 */
@Service
public class SimulatorService {

    /** A 1×1 PNG, standing in for a payment screenshot. */
    private static final byte[] SAMPLE_PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==");

    /** What the pretend customer did. {@code type}: TEXT, BUTTON, LIST, IMAGE or FORM_SUBMITTED. */
    public record Input(String type, String text, String id, String title, String fileName) {
    }

    public record Outbound(String text, List<InteractiveContent.Button> buttons, InteractiveContent.ListMessage list) {
    }

    public record State(String step, Map<String, Object> data, boolean handedOff) {
    }

    public record Response(List<Outbound> outbound, State state, OrderSummaryResponse order) {
    }

    private final CustomerService customerService;
    private final CustomerRepository customerRepository;
    private final ConversationService conversationService;
    private final ConversationRepository conversationRepository;
    private final MessageService messageService;
    private final AttachmentService attachmentService;
    private final BotService botService;
    private final OrderService orderService;
    private final PublicFormService formService;

    public SimulatorService(CustomerService customerService, CustomerRepository customerRepository,
                            ConversationService conversationService, ConversationRepository conversationRepository,
                            MessageService messageService, AttachmentService attachmentService, BotService botService,
                            OrderService orderService, PublicFormService formService) {
        this.customerService = customerService;
        this.customerRepository = customerRepository;
        this.conversationService = conversationService;
        this.conversationRepository = conversationRepository;
        this.messageService = messageService;
        this.attachmentService = attachmentService;
        this.botService = botService;
        this.orderService = orderService;
        this.formService = formService;
    }

    @Transactional
    public Response send(UUID tenantId, UserRole role, Input input) {
        requireOwnerOrAdmin(role);
        String type = input == null || input.type() == null ? "" : input.type();
        Customer customer = customerService.findOrCreateFromInbound(tenantId, SimulatorCustomer.PHONE, SimulatorCustomer.NAME);
        Conversation conversation = conversationService.findOrOpenForCustomer(tenantId, customer.getId());
        BotSession session = botService.sessionFor(tenantId, conversation.getId());
        if (session.getSimCursor() == null) {
            session.advanceSimCursor(Instant.now().minusMillis(1));
        }

        if (type.equals("FORM_SUBMITTED")) {
            CustomerOrder order = Optional.ofNullable(session.getOrderId())
                    .map(id -> orderService.getEntity(tenantId, id))
                    .orElseThrow(() -> new ResponseStatusException(BAD_REQUEST, "There is no form to submit yet"));
            formService.submitSample(order);
            return collect(tenantId, conversation.getId());
        }

        String waId = "sim-" + UUID.randomUUID();
        BotInput botInput = switch (type) {
            case "TEXT" -> {
                String text = required(input.text(), "text");
                Message m = messageService.recordInbound(tenantId, conversation.getId(), waId, text);
                yield new BotInput(tenantId, conversation.getId(), customer.getId(), InboundMessageRecorded.Kind.TEXT,
                        text.trim(), null, null);
            }
            case "BUTTON", "LIST" -> {
                String id = required(input.id(), "id");
                String title = input.title() == null ? id : input.title();
                messageService.recordInbound(tenantId, conversation.getId(), waId, title, id);
                yield new BotInput(tenantId, conversation.getId(), customer.getId(), InboundMessageRecorded.Kind.REPLY,
                        title, id, null);
            }
            case "IMAGE" -> {
                Attachment attachment = attachmentService.upload(tenantId, SAMPLE_PNG, "image/png", "payment-screenshot.png");
                Message m = messageService.recordInbound(tenantId, conversation.getId(), waId, "");
                attachment.linkToMessage(m.getId());
                yield new BotInput(tenantId, conversation.getId(), customer.getId(), InboundMessageRecorded.Kind.IMAGE,
                        "", null, attachment.getId());
            }
            default -> throw new ResponseStatusException(BAD_REQUEST, "Unknown simulator input type: " + type);
        };
        botService.handle(botInput);
        return collect(tenantId, conversation.getId());
    }

    @Transactional
    public Response poll(UUID tenantId, UserRole role) {
        requireOwnerOrAdmin(role);
        return simulatorConversation(tenantId)
                .map(c -> collect(tenantId, c.getId()))
                .orElseGet(SimulatorService::empty);
    }

    /** Closes the pretend chat: its bot memory is dropped, and the next message starts from the menu. */
    @Transactional
    public Response reset(UUID tenantId, UserRole role) {
        requireOwnerOrAdmin(role);
        simulatorConversation(tenantId).ifPresent(c -> conversationService.close(tenantId, c.getId()));
        return empty();
    }

    private Optional<Conversation> simulatorConversation(UUID tenantId) {
        return customerRepository.findByTenantIdAndPhone(tenantId, SimulatorCustomer.PHONE)
                .flatMap(customer -> conversationRepository.findFirstByTenantIdAndCustomerIdAndStatusIn(tenantId,
                        customer.getId(), List.of(ConversationStatus.OPEN, ConversationStatus.ASSIGNED)));
    }

    /** The bot's messages since the last call, and where the chat is now. */
    private Response collect(UUID tenantId, UUID conversationId) {
        Optional<BotSession> found = botService.session(tenantId, conversationId);
        if (found.isEmpty()) {
            return empty();
        }
        BotSession session = botService.sessionFor(tenantId, conversationId);
        Instant cursor = session.getSimCursor() == null ? Instant.EPOCH : session.getSimCursor();
        List<Message> sent = messageService.listOutboundSince(tenantId, conversationId, cursor);
        if (!sent.isEmpty()) {
            session.advanceSimCursor(sent.getLast().getCreatedAt());
        }
        List<Outbound> outbound = sent.stream().map(m -> {
            InteractiveContent interactive = messageService.interactiveOf(m);
            return new Outbound(m.getBody(), interactive == null ? null : interactive.buttons(),
                    interactive == null ? null : interactive.list());
        }).toList();
        OrderSummaryResponse order = session.getOrderId() == null ? null : orderService.summary(tenantId, session.getOrderId());
        return new Response(outbound, new State(session.getStep().name(), botService.dataOf(session), session.isHandedOff()), order);
    }

    private static Response empty() {
        return new Response(List.of(), new State(BotStep.START.name(), Map.of(), false), null);
    }

    private static String required(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(BAD_REQUEST, "Missing " + name);
        }
        return value;
    }

    private static void requireOwnerOrAdmin(UserRole role) {
        if (role != UserRole.OWNER && role != UserRole.ADMIN) {
            throw new AccessDeniedException("Only Owner or Admin can use the bot simulator");
        }
    }
}
