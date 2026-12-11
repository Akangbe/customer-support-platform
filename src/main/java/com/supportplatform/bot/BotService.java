package com.supportplatform.bot;

import com.supportplatform.conversation.Conversation;
import com.supportplatform.conversation.ConversationPriority;
import com.supportplatform.conversation.ConversationService;
import com.supportplatform.conversation.ConversationStatus;
import com.supportplatform.customer.CustomerService;
import com.supportplatform.message.InboundMessageRecorded;
import com.supportplatform.message.InteractiveContent;
import com.supportplatform.message.InteractiveContent.Button;
import com.supportplatform.message.MessageService;
import com.supportplatform.order.CustomerOrder;
import com.supportplatform.order.FormStatus;
import com.supportplatform.order.Naira;
import com.supportplatform.order.NerdFormDefinition;
import com.supportplatform.order.OrderService;
import com.supportplatform.order.OrderStatus;
import com.supportplatform.order.PriceService;
import com.supportplatform.order.PublicFormService;
import com.supportplatform.order.ServiceCode;
import com.supportplatform.order.ServicePrice;
import com.supportplatform.order.TenantPaymentDetails;
import com.supportplatform.tenant.Tenant;
import com.supportplatform.tenant.TenantRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * The rule-based ordering bot (docs/ritarock-bot.md): asks what the
 * customer wants, quotes from the tenant's price list, collects details,
 * sends bank details and takes the payment screenshot. No AI: every reply
 * is chosen by the step the chat is at and what the customer tapped.
 *
 * <p>The bot speaks only when the tenant has it turned on (or in the
 * simulator), and never while a person has the chat: once the conversation
 * is assigned, or after the bot has handed it over, it stays silent until
 * the conversation is closed.
 *
 * <p>A copy of this state machine runs in the browser for the frontend's
 * test-data mode (src/mocks/bot.ts). Keep the two in step.
 */
@Service
public class BotService {

    private static final Logger log = LoggerFactory.getLogger(BotService.class);

    static final String LAGOS_ABUJA = "Lagos or Abuja";
    static final String OTHER_STATES = "Other states";

    private static final Set<String> MENU_WORDS = Set.of("menu", "start", "restart");
    private static final Set<String> AGENT_WORDS = Set.of("agent", "person", "human", "staff");
    private static final Pattern PHONE = Pattern.compile("^(0\\d{10}|\\+234\\d{10})$");
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final TypeReference<LinkedHashMap<String, Object>> DATA_TYPE = new TypeReference<>() {
    };

    // Reply ids. Stable: a customer may tap a button from an old message.
    static final String MENU = "menu";
    static final String AGENT = "agent";
    static final String LINE_NYSC = "line_nysc";
    static final String LINE_NERD = "line_nerd";
    static final String SVC_PREFIX = "svc_";
    static final String LOC_LAGOS_ABUJA = "loc_lagos_abuja";
    static final String LOC_OTHER = "loc_other";
    static final String LOC_PRICE_PREFIX = "loc_price_";
    static final String MED_YES = "med_yes";
    static final String MED_NO = "med_no";
    static final String QUOTE_YES = "quote_yes";
    static final String NERD_YES = "nerd_yes";
    static final String PHONE_SAME = "phone_same";

    private static final Button TALK_TO_PERSON = new Button(AGENT, "Talk to a person");
    private static final Button MAIN_MENU = new Button(MENU, "Main menu");

    private final BotSessionRepository sessionRepository;
    private final ConversationService conversationService;
    private final CustomerService customerService;
    private final MessageService messageService;
    private final PriceService priceService;
    private final OrderService orderService;
    private final PublicFormService formService;
    private final TenantRepository tenantRepository;
    private final ObjectMapper objectMapper;

    public BotService(BotSessionRepository sessionRepository, ConversationService conversationService,
                      CustomerService customerService, MessageService messageService, PriceService priceService,
                      OrderService orderService, PublicFormService formService, TenantRepository tenantRepository,
                      ObjectMapper objectMapper) {
        this.sessionRepository = sessionRepository;
        this.conversationService = conversationService;
        this.customerService = customerService;
        this.messageService = messageService;
        this.priceService = priceService;
        this.orderService = orderService;
        this.formService = formService;
        this.tenantRepository = tenantRepository;
        this.objectMapper = objectMapper;
    }

    /** From a real WhatsApp message, after it is committed: its own transaction, so a fault cannot touch the message. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void handleInNewTransaction(BotInput input) {
        Tenant tenant = tenantRepository.findById(input.tenantId()).orElse(null);
        if (tenant != null && tenant.isBotEnabled() && startsOrContinues(tenant, input)) {
            run(input);
        }
    }

    /**
     * On a number shared with other uses (a trigger is set), the bot starts
     * only on a chat that mentions the trigger, and leaves every other chat
     * alone, without even recording a session. A chat it has started carries
     * on without the word.
     */
    private boolean startsOrContinues(Tenant tenant, BotInput input) {
        String trigger = tenant.getBotTrigger();
        if (trigger == null || trigger.isBlank()) {
            return true;
        }
        boolean started = session(input.tenantId(), input.conversationId())
                .map(s -> s.getStep() != BotStep.START)
                .orElse(false);
        return started || (input.kind() == InboundMessageRecorded.Kind.TEXT && mentions(input.text(), trigger));
    }

    /** "Hi RitaRock", "rita rock" and "RITAROCK!" all mention "RitaRock": case, spaces and punctuation are ignored. */
    static boolean mentions(String text, String trigger) {
        String word = lettersAndDigits(trigger);
        return !word.isEmpty() && lettersAndDigits(text).contains(word);
    }

    private static String lettersAndDigits(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{N}]", "");
    }

    /** From the simulator, which runs whether or not the tenant has the bot turned on. */
    @Transactional
    public void handle(BotInput input) {
        run(input);
    }

    @Transactional(readOnly = true)
    public Optional<BotSession> session(UUID tenantId, UUID conversationId) {
        return sessionRepository.findByTenantIdAndConversationId(tenantId, conversationId);
    }

    @Transactional
    public BotSession sessionFor(UUID tenantId, UUID conversationId) {
        return sessionRepository.findByTenantIdAndConversationId(tenantId, conversationId)
                .orElseGet(() -> sessionRepository.save(new BotSession(tenantId, conversationId)));
    }

    public Map<String, Object> dataOf(BotSession session) {
        return objectMapper.readValue(session.getData(), DATA_TYPE);
    }

    // ---- Events from staff and the public form -------------------------------

    /** Staff confirmed or rejected the screenshot: tell the customer, and move the chat on. */
    @Transactional
    public void paymentDecided(UUID tenantId, UUID orderId, boolean confirmed, String reason) {
        CustomerOrder order = orderService.getEntity(tenantId, orderId);
        Optional<BotSession> session = sessionRepository.findByTenantIdAndConversationId(tenantId, order.getConversationId())
                .filter(s -> orderId.equals(s.getOrderId()));
        if (confirmed) {
            session.filter(s -> !s.isHandedOff()).ifPresent(s -> s.moveTo(BotStep.DONE, s.getData()));
            send(order, "Your payment for " + order.getRef() + " is confirmed. Our team is now working on your "
                    + order.getService().getLabel() + ".");
        } else {
            session.filter(s -> !s.isHandedOff()).ifPresent(s -> s.moveTo(BotStep.AWAITING_PAYMENT, s.getData()));
            send(order, "We couldn't confirm your payment for " + order.getRef()
                    + (reason == null || reason.isBlank() ? "" : ": " + reason) + ".\n\nPlease send a clear screenshot of the payment.");
        }
    }

    /** The customer sent the NERD form: thank them and ask for payment. */
    @Transactional
    public void formSubmitted(UUID tenantId, UUID orderId) {
        CustomerOrder order = orderService.getEntity(tenantId, orderId);
        Optional<BotSession> session = sessionRepository.findByTenantIdAndConversationId(tenantId, order.getConversationId())
                .filter(s -> orderId.equals(s.getOrderId()));
        send(order, "We've received your form, thank you.");
        Optional<TenantPaymentDetails> bank = priceService.paymentDetails(tenantId);
        if (bank.isEmpty()) {
            send(order, "Our team will send you the payment details shortly.");
            session.ifPresent(s -> handOff(s, tenantId));
            return;
        }
        session.filter(s -> !s.isHandedOff()).ifPresent(s -> s.moveTo(BotStep.AWAITING_PAYMENT, s.getData()));
        send(order, bankText(order, bank.get()));
    }

    /** The conversation was closed: the next message starts from the menu. */
    @Transactional
    public void forget(UUID tenantId, UUID conversationId) {
        sessionRepository.deleteForConversation(tenantId, conversationId);
    }

    private void send(CustomerOrder order, String text) {
        messageService.sendBotMessage(order.getTenantId(), order.getConversationId(), text, null);
    }

    // ---- The state machine ----------------------------------------------------

    /** One customer message in, any number of bot messages out. */
    private void run(BotInput input) {
        Conversation conversation = conversationService.getWithinTenant(input.tenantId(), input.conversationId());
        if (conversation.getStatus() == ConversationStatus.ASSIGNED) {
            return; // a person has the chat
        }
        BotSession session = sessionFor(input.tenantId(), input.conversationId());
        if (session.isHandedOff()) {
            return;
        }
        Turn turn = new Turn(input, session, dataOf(session));
        try {
            step(turn);
        } finally {
            turn.save();
        }
    }

    /** The working state of one turn: the input, the session, and its answers so far. */
    private final class Turn {
        final BotInput input;
        final BotSession session;
        Map<String, Object> data;
        final String word;

        Turn(BotInput input, BotSession session, Map<String, Object> data) {
            this.input = input;
            this.session = session;
            this.data = data;
            this.word = input.text().toLowerCase(Locale.ROOT).trim();
        }

        String id() {
            return input.replyId();
        }

        boolean isTap(String id) {
            return id.equals(input.replyId());
        }

        /** Free text the customer typed (not a tap, not a file). */
        boolean typed() {
            return input.kind() == InboundMessageRecorded.Kind.TEXT;
        }

        void go(BotStep step) {
            session.moveTo(step, write(data));
        }

        void say(String text) {
            messageService.sendBotMessage(input.tenantId(), input.conversationId(), text, null);
        }

        void ask(String text, Button... buttons) {
            messageService.sendBotMessage(input.tenantId(), input.conversationId(), text, InteractiveContent.ofButtons(List.of(buttons)));
        }

        void askList(String text, String buttonLabel, InteractiveContent.Section section) {
            messageService.sendBotMessage(input.tenantId(), input.conversationId(), text,
                    InteractiveContent.ofList(buttonLabel, List.of(section)));
        }

        void save() {
            if (session.getStep() != BotStep.HANDED_OFF) {
                // moveTo resets misses; a plain data write must not.
                int misses = session.getMisses();
                session.moveTo(session.getStep(), write(data));
                for (int i = 0; i < misses; i++) {
                    session.miss();
                }
            }
        }
    }

    private void step(Turn t) {
        if (t.isTap(MENU) || (t.typed() && MENU_WORDS.contains(t.word))) {
            t.data = new LinkedHashMap<>();
            t.session.linkOrder(null);
            mainMenu(t);
            return;
        }
        if (t.isTap(AGENT) || (t.typed() && AGENT_WORDS.contains(t.word))) {
            handOff(t, "No problem.");
            return;
        }

        switch (t.session.getStep()) {
            case START -> mainMenu(t);
            case CHOOSE_LINE -> chooseLine(t);
            case NYSC_SERVICE -> nyscService(t);
            case NYSC_LOCATION -> nyscLocation(t);
            case NYSC_STATE_TEXT -> nyscStateText(t);
            case NYSC_MEDICAL -> nyscMedical(t);
            case NOT_OFFERED -> retry(t, () -> t.ask("Would you like to talk to someone on our team?", TALK_TO_PERSON, MAIN_MENU));
            case QUOTE -> quoteAnswer(t);
            case DETAILS_NAME -> detailsName(t);
            case DETAILS_PHONE -> detailsPhone(t);
            case DETAILS_EMAIL -> detailsEmail(t);
            case DETAILS_TEXT -> detailsText(t);
            case NERD_QUOTE -> nerdQuote(t);
            case NERD_FORM_SENT -> t.say("Please fill the form first using the link we sent. If it has expired, type \"menu\" to start again.");
            case AWAITING_PAYMENT, PAYMENT_TO_CHECK -> payment(t);
            case DONE -> done(t);
            case HANDED_OFF -> { /* unreachable: checked before */ }
        }
    }

    private void mainMenu(Turn t) {
        t.go(BotStep.CHOOSE_LINE);
        t.ask("Welcome to " + tenantName(t) + " 👋\nWhat can we help you with today?",
                new Button(LINE_NYSC, "NYSC services"), new Button(LINE_NERD, "NERD registration"), TALK_TO_PERSON);
    }

    private void chooseLine(Turn t) {
        if (t.isTap(LINE_NYSC)) {
            t.go(BotStep.NYSC_SERVICE);
            nyscList(t);
        } else if (t.isTap(LINE_NERD)) {
            Optional<ServicePrice> price = priceService.findActive(t.input.tenantId(), ServiceCode.NERD_REGISTRATION, null, false);
            if (price.isEmpty()) {
                handOff(t, "NERD registration is handled by our team directly.");
                return;
            }
            t.data.put("service", ServiceCode.NERD_REGISTRATION.name());
            t.data.put("priceKobo", price.get().getPriceKobo());
            t.go(BotStep.NERD_QUOTE);
            nerdQuestion(t, "NERD registration costs " + Naira.format(price.get().getPriceKobo())
                    + ".\n\nWe'll send you a secure form for your details and documents. Ready?");
        } else {
            retry(t, () -> t.ask("What can we help you with today?",
                    new Button(LINE_NYSC, "NYSC services"), new Button(LINE_NERD, "NERD registration"), TALK_TO_PERSON));
        }
    }

    private void nyscList(Turn t) {
        List<InteractiveContent.Row> rows = List.of(
                row(ServiceCode.DIRECT_POSTING), row(ServiceCode.INCAMP_REDEPLOYMENT), row(ServiceCode.OUTCAMP_REDEPLOYMENT),
                row(ServiceCode.INCAMP_PPA_POSTING), row(ServiceCode.RELOCATION), row(ServiceCode.MEDICAL_FITNESS));
        t.askList("Which NYSC service do you need?", "Choose a service", new InteractiveContent.Section("NYSC services", rows));
    }

    private static InteractiveContent.Row row(ServiceCode service) {
        return new InteractiveContent.Row(SVC_PREFIX + service.name(), service.getLabel(), null);
    }

    private void nyscService(Turn t) {
        ServiceCode service = t.id() != null && t.id().startsWith(SVC_PREFIX) ? parseService(t.id().substring(SVC_PREFIX.length())) : null;
        if (service == null || service == ServiceCode.NERD_REGISTRATION) {
            retry(t, () -> nyscList(t));
            return;
        }
        // TODO(RitaRock): no prices yet for relocation and medical fitness, so a person takes these.
        if (priceService.activeFor(t.input.tenantId(), service).isEmpty()) {
            handOff(t, service.getLabel() + " is handled by our team directly.");
            return;
        }
        t.data.put("service", service.name());
        t.go(BotStep.NYSC_LOCATION);
        locationQuestion(t, service);
    }

    private void locationQuestion(Turn t, ServiceCode service) {
        if (service == ServiceCode.INCAMP_PPA_POSTING) {
            List<InteractiveContent.Row> rows = priceService.activeFor(t.input.tenantId(), service).stream()
                    .filter(p -> !p.isMedical() && p.getOption() != null)
                    .limit(InteractiveContent.MAX_ROWS)
                    .map(p -> new InteractiveContent.Row(LOC_PRICE_PREFIX + p.getId(), clip(p.getOption(), InteractiveContent.MAX_ROW_TITLE),
                            Naira.format(p.getPriceKobo())))
                    .toList();
            t.askList("Which state is your camp in?", "Choose a state", new InteractiveContent.Section("States we cover", rows));
            return;
        }
        t.ask(service.getLabel() + ": where do you want to be posted?",
                new Button(LOC_LAGOS_ABUJA, LAGOS_ABUJA), new Button(LOC_OTHER, "Another state"), MAIN_MENU);
    }

    private void nyscLocation(Turn t) {
        ServiceCode service = serviceOf(t);
        if (service == ServiceCode.INCAMP_PPA_POSTING) {
            Optional<ServicePrice> price = t.id() != null && t.id().startsWith(LOC_PRICE_PREFIX)
                    ? priceById(t, t.id().substring(LOC_PRICE_PREFIX.length()))
                    : Optional.empty();
            if (price.isEmpty()) {
                retry(t, () -> locationQuestion(t, service));
                return;
            }
            t.data.put("option", price.get().getOption());
            t.data.put("isMedical", false);
            quote(t);
        } else if (t.isTap(LOC_LAGOS_ABUJA)) {
            t.data.put("option", LAGOS_ABUJA);
            t.data.remove("chosenState");
            t.go(BotStep.NYSC_MEDICAL);
            medicalQuestion(t);
        } else if (t.isTap(LOC_OTHER)) {
            t.go(BotStep.NYSC_STATE_TEXT);
            t.say("Please type the name of the state you want, e.g. Kaduna.");
        } else {
            retry(t, () -> locationQuestion(t, service));
        }
    }

    private void nyscStateText(Turn t) {
        Optional<String> state = t.typed() ? matchState(t.input.text()) : Optional.empty();
        if (state.isEmpty()) {
            retry(t, () -> t.say("Please type the name of a Nigerian state, e.g. Kaduna."));
            return;
        }
        boolean lagosOrAbuja = state.get().equals("Lagos") || state.get().startsWith("FCT");
        t.data.put("option", lagosOrAbuja ? LAGOS_ABUJA : OTHER_STATES);
        t.data.put("chosenState", state.get());
        t.go(BotStep.NYSC_MEDICAL);
        medicalQuestion(t);
    }

    /** "kaduna", "Kaduna State", "abuja", "FCT" → the state's name, or empty. */
    static Optional<String> matchState(String typed) {
        String value = typed.toLowerCase(Locale.ROOT).replace(".", "").replaceAll("\\s+state$", "").replaceAll("\\s+", " ").trim();
        if (value.equals("abuja") || value.equals("fct") || value.equals("fct abuja")) {
            return Optional.of("FCT (Abuja)");
        }
        return NerdFormDefinition.NIGERIAN_STATES.stream().filter(s -> s.equalsIgnoreCase(value)).findFirst();
    }

    private void medicalQuestion(Turn t) {
        t.ask("Are you a medical professional (doctor, nurse, pharmacist, etc.)?",
                new Button(MED_YES, "Yes"), new Button(MED_NO, "No"));
    }

    private void nyscMedical(Turn t) {
        ServiceCode service = serviceOf(t);
        if (t.isTap(MED_YES)) {
            if (service.isRedeployment()) {
                t.go(BotStep.NOT_OFFERED);
                t.ask("Sorry, we don't offer " + service.getLabel().toLowerCase(Locale.ROOT)
                        + " for medical professionals.\n\nWould you like to talk to someone on our team?", TALK_TO_PERSON, MAIN_MENU);
                return;
            }
            t.data.put("isMedical", true);
            quote(t);
        } else if (t.isTap(MED_NO)) {
            t.data.put("isMedical", false);
            quote(t);
        } else {
            retry(t, () -> medicalQuestion(t));
        }
    }

    private void quote(Turn t) {
        ServiceCode service = serviceOf(t);
        String option = (String) t.data.get("option");
        boolean medical = Boolean.TRUE.equals(t.data.get("isMedical"));
        Optional<ServicePrice> price = priceService.findActive(t.input.tenantId(), service, option, medical);
        if (price.isEmpty()) {
            handOff(t, "We don't have a set price for " + service.getLabel() + " with those choices yet.");
            return;
        }
        t.data.put("priceKobo", price.get().getPriceKobo());
        t.go(BotStep.QUOTE);
        String where = medical ? "medical professional" : option;
        t.ask(service.getLabel() + (where == null ? "" : " (" + where + ")") + ": " + Naira.format(price.get().getPriceKobo())
                + ".\n\nShall we go ahead?", new Button(QUOTE_YES, "Yes, continue"), TALK_TO_PERSON, MAIN_MENU);
    }

    private void quoteAnswer(Turn t) {
        if (t.isTap(QUOTE_YES)) {
            t.go(BotStep.DETAILS_NAME);
            t.say("Great. What is your full name (as on your NYSC documents)?");
        } else {
            retry(t, () -> t.ask("Shall we go ahead?", new Button(QUOTE_YES, "Yes, continue"), TALK_TO_PERSON, MAIN_MENU));
        }
    }

    // TODO(RitaRock): which details each NYSC service needs is not yet known;
    // for now: full name, phone, email and one free-text field.
    private void detailsName(Turn t) {
        String name = t.input.text();
        if (!t.typed() || name.length() < 3 || name.length() > 100) {
            retry(t, () -> t.say("Please type your full name."));
            return;
        }
        t.data.put("fullName", name);
        t.go(BotStep.DETAILS_PHONE);
        phoneQuestion(t);
    }

    private void phoneQuestion(Turn t) {
        String phone = customerService.getWithinTenant(t.input.tenantId(), t.input.customerId()).getPhone();
        t.ask("Which phone number should we use? Tap below to use " + phone + ", or type another.",
                new Button(PHONE_SAME, "Use this number"));
    }

    private void detailsPhone(Turn t) {
        String phone = t.isTap(PHONE_SAME)
                ? customerService.getWithinTenant(t.input.tenantId(), t.input.customerId()).getPhone()
                : t.typed() ? t.input.text().replaceAll("[\\s-]", "") : "";
        if (!t.isTap(PHONE_SAME) && !PHONE.matcher(phone).matches()) {
            retry(t, () -> t.ask("Please type a phone number like 08012345678.", new Button(PHONE_SAME, "Use this number")));
            return;
        }
        t.data.put("phone", phone);
        t.go(BotStep.DETAILS_EMAIL);
        t.say("What is your email address?");
    }

    private void detailsEmail(Turn t) {
        String email = t.input.text();
        if (!t.typed() || email.length() > 200 || !EMAIL.matcher(email).matches()) {
            retry(t, () -> t.say("Please type a valid email address."));
            return;
        }
        t.data.put("email", email);
        t.go(BotStep.DETAILS_TEXT);
        t.say("Anything else we should know? (e.g. your call-up number or current state). Type \"none\" if not.");
    }

    private void detailsText(Turn t) {
        if (!t.typed() || t.input.text().isEmpty()) {
            retry(t, () -> t.say("Please type any other details, or \"none\"."));
            return;
        }
        String details = clip(t.input.text(), 1000);
        ServiceCode service = serviceOf(t);
        boolean medical = Boolean.TRUE.equals(t.data.get("isMedical"));
        List<OrderService.Answer> answers = new ArrayList<>();
        answers.add(new OrderService.Answer("fullName", "Full name", "Customer", (String) t.data.get("fullName")));
        answers.add(new OrderService.Answer("phone", "Phone", "Customer", (String) t.data.get("phone")));
        answers.add(new OrderService.Answer("email", "Email", "Customer", (String) t.data.get("email")));
        answers.add(new OrderService.Answer("details", "Other details", "Customer", details));
        if (t.data.get("chosenState") instanceof String state) {
            answers.add(new OrderService.Answer("state", "State typed by customer", "Choice", state));
        }

        CustomerOrder order = orderService.createFromBot(t.input.tenantId(), t.input.customerId(), t.input.conversationId(),
                service, medical ? null : (String) t.data.get("option"), medical, priceKobo(t), null, answers);
        t.session.linkOrder(order.getId());
        t.data.put("orderRef", order.getRef());

        Optional<TenantPaymentDetails> bank = priceService.paymentDetails(t.input.tenantId());
        t.say("Thank you. Your order number is " + order.getRef() + ".");
        if (bank.isEmpty()) {
            handOff(t, "Our team will send you the payment details shortly.");
            return;
        }
        t.go(BotStep.AWAITING_PAYMENT);
        t.say(bankText(order, bank.get()));
    }

    private void nerdQuestion(Turn t, String text) {
        t.ask(text, new Button(NERD_YES, "Get the form"), TALK_TO_PERSON, MAIN_MENU);
    }

    private void nerdQuote(Turn t) {
        if (!t.isTap(NERD_YES)) {
            retry(t, () -> nerdQuestion(t, "Ready for the form?"));
            return;
        }
        CustomerOrder order = orderService.createFromBot(t.input.tenantId(), t.input.customerId(), t.input.conversationId(),
                ServiceCode.NERD_REGISTRATION, null, false, priceKobo(t), FormStatus.SENT, List.of());
        t.session.linkOrder(order.getId());
        t.data.put("orderRef", order.getRef());
        String link = formService.issueLink(order);
        t.go(BotStep.NERD_FORM_SENT);
        t.say("Your order number is " + order.getRef() + ".\n\nPlease fill this form (it takes about 10 minutes, and you'll "
                + "need your documents ready):\n" + link + "\n\nThe link works for 7 days.");
    }

    private void payment(Turn t) {
        Optional<CustomerOrder> order = linkedOrder(t);
        if (order.isEmpty() || order.get().getStatus() == OrderStatus.CANCELLED) {
            t.data = new LinkedHashMap<>();
            t.session.linkOrder(null);
            t.say("This order is no longer open.");
            mainMenu(t);
            return;
        }
        CustomerOrder o = order.get();
        if (t.input.kind() == InboundMessageRecorded.Kind.IMAGE && t.input.attachmentId() != null
                && (o.getStatus() == OrderStatus.AWAITING_PAYMENT || o.getStatus() == OrderStatus.PAYMENT_TO_CHECK)) {
            orderService.recordPayment(t.input.tenantId(), o.getId(), t.input.attachmentId());
            t.go(BotStep.PAYMENT_TO_CHECK);
            t.say("Thank you! We've received your payment screenshot for " + o.getRef() + ". We'll confirm it shortly.");
            return;
        }
        if (t.session.getStep() == BotStep.PAYMENT_TO_CHECK || o.getStatus() == OrderStatus.PAYMENT_TO_CHECK) {
            t.say("We're still checking your payment for " + o.getRef() + ". We'll message you as soon as it's confirmed.");
            return;
        }
        if (o.getStatus() != OrderStatus.AWAITING_PAYMENT) {
            done(t);
            return;
        }
        Optional<TenantPaymentDetails> bank = priceService.paymentDetails(t.input.tenantId());
        if (bank.isEmpty()) {
            handOff(t, "Our team will send you the payment details shortly.");
            return;
        }
        t.say(t.input.kind() == InboundMessageRecorded.Kind.OTHER_MEDIA
                ? "Please send the payment screenshot as a photo.\n\n" + bankText(o, bank.get())
                : bankText(o, bank.get()));
    }

    private void done(Turn t) {
        String ref = linkedOrder(t).map(CustomerOrder::getRef).orElse("your order");
        t.say("Your payment for " + ref + " is confirmed and our team is working on it. Type \"menu\" to start a new request.");
    }

    // ---- Helpers ---------------------------------------------------------------

    /** Re-asks once; the second miss at the same step hands the chat to a person. */
    private void retry(Turn t, Runnable reAsk) {
        if (t.session.miss() >= 2) {
            handOff(t, "Sorry, I didn't understand that.");
            return;
        }
        t.say("Sorry, I didn't get that.");
        reAsk.run();
    }

    private void handOff(Turn t, String reason) {
        t.say(reason + "\n\nA member of our team will reply to you here shortly.");
        handOff(t.session, t.input.tenantId());
    }

    /** Marks the chat for a person: the bot goes quiet and the conversation is raised to HIGH so it stands out. */
    private void handOff(BotSession session, UUID tenantId) {
        session.handOff();
        Conversation conversation = conversationService.getWithinTenant(tenantId, session.getConversationId());
        if (conversation.getStatus() != ConversationStatus.CLOSED
                && conversation.getPriority().ordinal() < ConversationPriority.HIGH.ordinal()) {
            conversationService.updatePriority(tenantId, session.getConversationId(), ConversationPriority.HIGH);
        }
    }

    private Optional<CustomerOrder> linkedOrder(Turn t) {
        return t.session.getOrderId() == null ? Optional.empty()
                : Optional.of(orderService.getEntity(t.input.tenantId(), t.session.getOrderId()));
    }

    private Optional<ServicePrice> priceById(Turn t, String id) {
        try {
            UUID priceId = UUID.fromString(id);
            return priceService.activeFor(t.input.tenantId(), ServiceCode.INCAMP_PPA_POSTING).stream()
                    .filter(p -> p.getId().equals(priceId)).findFirst();
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    private static ServiceCode serviceOf(Turn t) {
        return ServiceCode.valueOf((String) t.data.get("service"));
    }

    private static ServiceCode parseService(String name) {
        try {
            return ServiceCode.valueOf(name);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static long priceKobo(Turn t) {
        return ((Number) t.data.get("priceKobo")).longValue();
    }

    static String bankText(CustomerOrder order, TenantPaymentDetails bank) {
        return "Please pay " + Naira.format(order.getPriceKobo()) + " to:\n\n" + bank.getAccountName() + "\n"
                + bank.getAccountNumber() + "\n" + bank.getBankName() + "\n\nUse " + order.getRef()
                + " as the narration, then send a screenshot of the payment here.";
    }

    private String tenantName(Turn t) {
        return tenantRepository.findById(t.input.tenantId()).map(Tenant::botName).orElse("us");
    }

    private String write(Map<String, Object> data) {
        return objectMapper.writeValueAsString(data);
    }

    private static String clip(String value, int max) {
        return value.length() <= max ? value : value.substring(0, max);
    }

    static {
        // The canned buttons are built once; a limit broken here fails at start-up, not mid-chat.
        log.debug("Bot buttons: {}, {}", TALK_TO_PERSON, MAIN_MENU);
    }
}
