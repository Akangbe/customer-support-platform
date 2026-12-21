package com.supportplatform.order;

import com.supportplatform.audit.AuditAction;
import com.supportplatform.audit.AuditEvent;
import com.supportplatform.customer.Customer;
import com.supportplatform.customer.CustomerRepository;
import com.supportplatform.order.dto.OrderDetailResponse;
import com.supportplatform.order.dto.OrderListResponse;
import com.supportplatform.order.dto.OrderSummaryResponse;
import com.supportplatform.storage.Attachment;
import com.supportplatform.storage.AttachmentService;
import com.supportplatform.tenant.TenantRepository;
import com.supportplatform.user.User;
import com.supportplatform.user.UserRepository;
import com.supportplatform.user.UserRole;
import com.supportplatform.user.UserStatus;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/**
 * Orders the bot takes and staff work through (docs/ritarock-bot.md).
 * Every staff role may work orders; every staff action is audited.
 * Tenant scoping is by the caller's tenant on every query: an order id
 * from another tenant is a 404, never a 403.
 */
@Service
public class OrderService {

    private static final int MAX_PAGE_SIZE = 100;

    private final CustomerOrderRepository orderRepository;
    private final OrderFieldRepository fieldRepository;
    private final OrderFileRepository fileRepository;
    private final OrderPaymentRepository paymentRepository;
    private final FormTokenRepository formTokenRepository;
    private final CustomerRepository customerRepository;
    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final AttachmentService attachmentService;
    private final ApplicationEventPublisher eventPublisher;

    public OrderService(CustomerOrderRepository orderRepository, OrderFieldRepository fieldRepository,
                        OrderFileRepository fileRepository, OrderPaymentRepository paymentRepository,
                        FormTokenRepository formTokenRepository, CustomerRepository customerRepository, UserRepository userRepository,
                        TenantRepository tenantRepository, AttachmentService attachmentService,
                        ApplicationEventPublisher eventPublisher) {
        this.orderRepository = orderRepository;
        this.fieldRepository = fieldRepository;
        this.fileRepository = fileRepository;
        this.paymentRepository = paymentRepository;
        this.formTokenRepository = formTokenRepository;
        this.customerRepository = customerRepository;
        this.userRepository = userRepository;
        this.tenantRepository = tenantRepository;
        this.attachmentService = attachmentService;
        this.eventPublisher = eventPublisher;
    }

    // ---- Used by the bot ----------------------------------------------------

    /** One answer to keep with a new order, in the order given. */
    public record Answer(String key, String label, String section, String value) {
    }

    @Transactional
    public CustomerOrder createFromBot(UUID tenantId, UUID customerId, UUID conversationId, ServiceCode service,
                                       String option, boolean medical, long priceKobo, FormStatus formStatus,
                                       List<Answer> answers) {
        String prefix = tenantRepository.findById(tenantId).map(t -> t.getOrderRefPrefix()).orElse("ORD");
        String ref = prefix + "-" + orderRepository.nextRefNumber();
        CustomerOrder order = orderRepository.save(new CustomerOrder(tenantId, ref, customerId, conversationId, service,
                option, medical, priceKobo, formStatus));
        saveAnswers(order, answers);
        changed(order);
        return order;
    }

    /** Replaces an order's answers: the public form may be filled in after the order exists. */
    @Transactional
    public void replaceAnswers(CustomerOrder order, List<Answer> answers) {
        fieldRepository.deleteAllForOrder(order.getId());
        saveAnswers(order, answers);
    }

    private void saveAnswers(CustomerOrder order, List<Answer> answers) {
        int sort = 0;
        for (Answer answer : answers) {
            fieldRepository.save(new OrderField(order.getTenantId(), order.getId(), answer.key(), answer.label(),
                    answer.section(), answer.value(), sort++));
        }
    }

    /** The customer says they have sent the details and documents in the chat, so the order can be paid. */
    @Transactional
    public void detailsReceivedInChat(UUID tenantId, UUID orderId) {
        CustomerOrder order = lock(tenantId, orderId);
        order.formSubmitted();
        changed(order);
    }

    /** Orders of this chat that are ready to be paid: what a screenshot could be for. */
    @Transactional(readOnly = true)
    public List<CustomerOrder> readyToPay(UUID tenantId, UUID conversationId) {
        return orderRepository.findAllByTenantIdAndConversationIdAndStatus(tenantId, conversationId, OrderStatus.AWAITING_PAYMENT)
                .stream().filter(order -> !order.isFormPending()).toList();
    }

    /** A screenshot the customer sent while the order waits for payment. */
    @Transactional
    public CustomerOrder recordPayment(UUID tenantId, UUID orderId, UUID attachmentId) {
        CustomerOrder order = lock(tenantId, orderId);
        order.paymentReceived();
        paymentRepository.findAllByOrderIdOrderBySubmittedAtDesc(orderId).forEach(OrderPayment::supersede);
        paymentRepository.save(new OrderPayment(tenantId, orderId, attachmentId));
        changed(order);
        eventPublisher.publishEvent(new PaymentReceivedEvent(tenantId, orderId));
        return order;
    }

    @Transactional(readOnly = true)
    public CustomerOrder getEntity(UUID tenantId, UUID orderId) {
        return orderRepository.findByIdAndTenantId(orderId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Order not found"));
    }

    // ---- Staff --------------------------------------------------------------

    @Transactional(readOnly = true)
    public OrderListResponse list(UUID tenantId, OrderStatus status, ServiceCode service, String search, int page, int size) {
        int pageSize = Math.clamp(size, 1, MAX_PAGE_SIZE);
        String term = search == null ? "" : search.trim().toLowerCase();
        String digits = term.replaceAll("\\D", "");
        // A local number typed as 0803... is stored as +234803...: match on what follows the 0.
        String phoneDigits = digits.length() >= 4 ? digits.replaceFirst("^0", "") : "";
        boolean anySearch = term.isEmpty();
        String refPattern = "%" + term.replace("%", "").replace("_", "") + "%";
        String phonePattern = "%" + phoneDigits + "%";

        Page<CustomerOrder> result = orderRepository.search(tenantId, status == null, status, service == null, service,
                anySearch, refPattern, phoneDigits, phonePattern, PageRequest.of(Math.max(page, 0), pageSize));

        Map<OrderStatus, Long> counts = new EnumMap<>(OrderStatus.class);
        for (OrderStatus s : OrderStatus.values()) {
            counts.put(s, 0L);
        }
        for (Object[] row : orderRepository.countByStatus(tenantId, service == null, service, anySearch, refPattern,
                phoneDigits, phonePattern)) {
            counts.put((OrderStatus) row[0], (Long) row[1]);
        }

        return new OrderListResponse(summaries(result.getContent()), result.getTotalElements(), result.getNumber(),
                pageSize, counts);
    }

    @Transactional(readOnly = true)
    public OrderSummaryResponse summary(UUID tenantId, UUID orderId) {
        return summaries(List.of(getEntity(tenantId, orderId))).getFirst();
    }

    @Transactional
    public OrderDetailResponse get(UUID tenantId, UUID orderId) {
        CustomerOrder order = getEntity(tenantId, orderId);
        if (order.getFormStatus() == FormStatus.SENT && formLinkLapsed(order)) {
            order.formExpired();
        }
        return detail(order);
    }

    @Transactional
    public OrderDetailResponse confirmPayment(UUID tenantId, UUID actorUserId, UUID orderId) {
        CustomerOrder order = lock(tenantId, orderId);
        OrderPayment payment = pendingPayment(order);
        order.paymentConfirmed();
        payment.confirm(actorUserId);
        audit(order, actorUserId, AuditAction.ORDER_PAYMENT_CONFIRMED,
                "Confirmed the " + Naira.format(order.getPriceKobo()) + " payment for " + order.getRef());
        eventPublisher.publishEvent(new OrderPaymentDecidedEvent(tenantId, order.getId(), true, null));
        return detail(order);
    }

    @Transactional
    public OrderDetailResponse rejectPayment(UUID tenantId, UUID actorUserId, UUID orderId, String reason) {
        CustomerOrder order = lock(tenantId, orderId);
        OrderPayment payment = pendingPayment(order);
        order.paymentRejected();
        payment.reject(actorUserId, reason.trim());
        audit(order, actorUserId, AuditAction.ORDER_PAYMENT_REJECTED,
                "Rejected the payment for " + order.getRef() + ": " + reason.trim());
        eventPublisher.publishEvent(new OrderPaymentDecidedEvent(tenantId, order.getId(), false, reason.trim()));
        return detail(order);
    }

    @Transactional
    public OrderDetailResponse assign(UUID tenantId, UUID actorUserId, UUID orderId, UUID assigneeId) {
        CustomerOrder order = lock(tenantId, orderId);
        if (order.getStatus().isClosed()) {
            throw new InvalidOrderStateException("This order is already closed");
        }
        String assigneeName = "nobody";
        if (assigneeId != null) {
            User assignee = userRepository.findById(assigneeId)
                    .filter(u -> tenantId.equals(u.getTenantId()))
                    .filter(u -> u.getStatus() == UserStatus.ACTIVE && u.getRole() != UserRole.CLIENT)
                    .orElseThrow(() -> new ResponseStatusException(BAD_REQUEST, "That person cannot be assigned orders"));
            assigneeName = assignee.getName();
        }
        order.assignTo(assigneeId);
        audit(order, actorUserId, AuditAction.ORDER_ASSIGNED, "Assigned " + order.getRef() + " to " + assigneeName);
        return detail(order);
    }

    @Transactional
    public OrderDetailResponse changeStatus(UUID tenantId, UUID actorUserId, UUID orderId, OrderStatus next) {
        CustomerOrder order = lock(tenantId, orderId);
        OrderStatus before = order.getStatus();
        order.advanceTo(next);
        forgetPasswordOnceClosed(order);
        audit(order, actorUserId, AuditAction.ORDER_STATUS_CHANGED,
                "Moved " + order.getRef() + " from " + before + " to " + next);
        return detail(order);
    }

    @Transactional
    public OrderDetailResponse cancel(UUID tenantId, UUID actorUserId, UUID orderId, String reason) {
        CustomerOrder order = lock(tenantId, orderId);
        order.cancel(reason.trim());
        forgetPasswordOnceClosed(order);
        audit(order, actorUserId, AuditAction.ORDER_CANCELLED, "Cancelled " + order.getRef() + ": " + reason.trim());
        return detail(order);
    }

    /**
     * The customer's NYSC portal password. Owner and Admin only, and each
     * look is audited; the order page itself says only that there is one.
     */
    @Transactional
    public String revealPortalPassword(UUID tenantId, UUID actorUserId, UserRole role, UUID orderId) {
        if (role != UserRole.OWNER && role != UserRole.ADMIN) {
            throw new AccessDeniedException("Only Owner or Admin can see a customer's portal password");
        }
        CustomerOrder order = getEntity(tenantId, orderId);
        String password = answer(order, NyscFormDefinition.PORTAL_PASSWORD)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "There is no password on this order"));
        eventPublisher.publishEvent(new AuditEvent(tenantId, actorUserId, AuditAction.ORDER_PASSWORD_VIEWED, "ORDER", orderId,
                "Viewed the customer's NYSC portal password on " + order.getRef()));
        return password;
    }

    /** The password is needed only while the work is being done. */
    private void forgetPasswordOnceClosed(CustomerOrder order) {
        if (order.getStatus().isClosed()) {
            fieldRepository.deleteAnswer(order.getId(), NyscFormDefinition.PORTAL_PASSWORD);
        }
    }

    Optional<String> answer(CustomerOrder order, String key) {
        return fieldRepository.findByOrderIdAndKey(order.getId(), key).map(OrderField::getValue);
    }

    // ---- Mapping ------------------------------------------------------------

    private CustomerOrder lock(UUID tenantId, UUID orderId) {
        return orderRepository.lockByIdAndTenantId(orderId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Order not found"));
    }

    private OrderPayment pendingPayment(CustomerOrder order) {
        return paymentRepository.findAllByOrderIdOrderBySubmittedAtDesc(order.getId()).stream()
                .filter(p -> p.getStatus() == PaymentStatus.PENDING_REVIEW)
                .findFirst()
                .orElseThrow(() -> new InvalidOrderStateException("There is no payment waiting to be checked"));
    }

    /** The newest form link for the order has run out unused, so the order page should say EXPIRED. */
    private boolean formLinkLapsed(CustomerOrder order) {
        return formTokenRepository.findFirstByOrderIdOrderByCreatedAtDesc(order.getId())
                .map(token -> !token.isUsed() && token.isExpired(java.time.Instant.now()))
                .orElse(false);
    }

    /** Every staff action is audited and tells the other staff screens to refresh. */
    private void audit(CustomerOrder order, UUID actorUserId, AuditAction action, String detail) {
        eventPublisher.publishEvent(new AuditEvent(order.getTenantId(), actorUserId, action, "ORDER", order.getId(), detail));
        changed(order);
    }

    void changed(CustomerOrder order) {
        eventPublisher.publishEvent(new OrderChangedEvent(order.getTenantId(), order.getId()));
    }

    private List<OrderSummaryResponse> summaries(List<CustomerOrder> orders) {
        Map<UUID, Customer> customers = byId(customerRepository.findAllById(
                orders.stream().map(CustomerOrder::getCustomerId).collect(Collectors.toSet())), Customer::getId);
        Map<UUID, User> users = byId(userRepository.findAllById(
                orders.stream().map(CustomerOrder::getAssignedUserId).filter(Objects::nonNull).collect(Collectors.toSet())), User::getId);
        return orders.stream().map(order -> {
            Customer customer = customers.get(order.getCustomerId());
            User assignee = order.getAssignedUserId() == null ? null : users.get(order.getAssignedUserId());
            return new OrderSummaryResponse(order.getId(), order.getRef(), order.getCustomerId(),
                    customer == null ? null : customer.getName(), customer == null ? null : customer.getPhone(),
                    order.getConversationId(), order.getService(), order.getOption(), order.isMedical(),
                    order.getPriceKobo(), order.getStatus(), order.getAssignedUserId(),
                    assignee == null ? null : assignee.getName(), order.getCreatedAt(), order.getUpdatedAt());
        }).toList();
    }

    private OrderDetailResponse detail(CustomerOrder order) {
        OrderSummaryResponse s = summaries(List.of(order)).getFirst();
        UUID tenantId = order.getTenantId();

        List<OrderDetailResponse.Field> fields = fieldRepository.findAllByOrderIdOrderBySortOrderAsc(order.getId()).stream()
                .map(f -> {
                    boolean secret = NyscFormDefinition.PORTAL_PASSWORD.equals(f.getKey());
                    return new OrderDetailResponse.Field(f.getKey(), f.getLabel(), f.getSection(), secret ? "" : f.getValue(), secret);
                })
                .toList();

        List<OrderDetailResponse.File> files = fileRepository.findAllByOrderId(order.getId()).stream()
                .sorted(java.util.Comparator.comparing(OrderFile::getKind))
                .map(file -> {
                    Attachment a = attachmentService.getWithinTenant(tenantId, file.getAttachmentId());
                    return new OrderDetailResponse.File(file.getId(), file.getKind(), a.getFileName(), a.getContentType(),
                            a.getSizeBytes(), attachmentService.presignedUrlFor(a));
                }).toList();

        List<OrderPayment> payments = paymentRepository.findAllByOrderIdOrderBySubmittedAtDesc(order.getId());
        Map<UUID, User> reviewers = byId(userRepository.findAllById(payments.stream().map(OrderPayment::getReviewedBy)
                .filter(Objects::nonNull).collect(Collectors.toSet())), User::getId);
        List<OrderDetailResponse.Payment> paymentViews = payments.stream().map(p -> {
            Attachment screenshot = attachmentService.getWithinTenant(tenantId, p.getAttachmentId());
            User reviewer = p.getReviewedBy() == null ? null : reviewers.get(p.getReviewedBy());
            return new OrderDetailResponse.Payment(p.getId(), p.getStatus(), attachmentService.presignedUrlFor(screenshot),
                    p.getSubmittedAt(), reviewer == null ? null : reviewer.getName(), p.getReviewedAt(), p.getRejectReason());
        }).toList();

        return new OrderDetailResponse(s.id(), s.ref(), s.customerId(), s.customerName(), s.customerPhone(),
                s.conversationId(), s.service(), s.option(), s.isMedical(), s.priceKobo(), s.status(), s.assignedUserId(),
                s.assignedUserName(), s.createdAt(), s.updatedAt(), fields, files, paymentViews, order.getFormStatus());
    }

    private static <T> Map<UUID, T> byId(Collection<T> items, Function<T, UUID> id) {
        Map<UUID, T> map = new LinkedHashMap<>();
        items.forEach(item -> map.put(id.apply(item), item));
        return map;
    }
}
