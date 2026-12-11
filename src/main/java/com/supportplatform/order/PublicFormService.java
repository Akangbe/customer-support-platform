package com.supportplatform.order;

import com.supportplatform.common.error.ErrorResponse;
import com.supportplatform.order.dto.PublicFormDtos;
import com.supportplatform.storage.Attachment;
import com.supportplatform.storage.AttachmentService;
import com.supportplatform.tenant.Tenant;
import com.supportplatform.tenant.TenantRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.unit.DataSize;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.GONE;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/**
 * The no-login NERD form (docs/ritarock-bot.md). Every call is authorised
 * by the link's token alone: 256 random bits, kept only as a SHA-256 hash,
 * valid for seven days and for one submission. Everything the browser
 * checks is checked again here.
 */
@Service
public class PublicFormService {

    public static final Duration LINK_LIFETIME = Duration.ofDays(7);
    private static final ZoneId LAGOS = ZoneId.of("Africa/Lagos");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final FormTokenRepository tokenRepository;
    private final CustomerOrderRepository orderRepository;
    private final OrderFileRepository fileRepository;
    private final OrderService orderService;
    private final AttachmentService attachmentService;
    private final TenantRepository tenantRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final String urlTemplate;
    private final long maxFileBytes;

    public PublicFormService(FormTokenRepository tokenRepository, CustomerOrderRepository orderRepository,
                             OrderFileRepository fileRepository, OrderService orderService,
                             AttachmentService attachmentService, TenantRepository tenantRepository,
                             ApplicationEventPublisher eventPublisher,
                             @Value("${app.forms.public-url-template}") String urlTemplate,
                             @Value("${app.forms.max-file-size}") DataSize maxFileSize) {
        this.tokenRepository = tokenRepository;
        this.orderRepository = orderRepository;
        this.fileRepository = fileRepository;
        this.orderService = orderService;
        this.attachmentService = attachmentService;
        this.tenantRepository = tenantRepository;
        this.eventPublisher = eventPublisher;
        this.urlTemplate = urlTemplate;
        this.maxFileBytes = maxFileSize.toBytes();
    }

    /** A new link for the order's form. The raw token exists only in the returned URL. */
    @Transactional
    public String issueLink(CustomerOrder order) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        tokenRepository.save(new FormToken(order.getTenantId(), order.getId(), hash(token), Instant.now().plus(LINK_LIFETIME)));
        return urlTemplate.formatted(token);
    }

    @Transactional(readOnly = true)
    public PublicFormDtos.FormInfo info(String token) {
        FormToken formToken = tokenRepository.findByTokenHash(hash(token))
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "This link is not valid."));
        CustomerOrder order = orderService.getEntity(formToken.getTenantId(), formToken.getOrderId());
        String tenantName = tenantRepository.findById(formToken.getTenantId()).map(Tenant::getName).orElse("");
        PublicFormDtos.TokenStatus status = formToken.isUsed() ? PublicFormDtos.TokenStatus.USED
                : formToken.isExpired(Instant.now()) ? PublicFormDtos.TokenStatus.EXPIRED
                : PublicFormDtos.TokenStatus.OPEN;
        return new PublicFormDtos.FormInfo(status, tenantName, order.getRef(), order.getService().getLabel(),
                order.getPriceKobo(), formToken.getExpiresAt(), maxFileBytes);
    }

    @Transactional
    public PublicFormDtos.UploadedFile upload(String token, OrderFileKind kind, MultipartFile file) {
        FormToken formToken = open(tokenRepository.findByTokenHash(hash(token)));
        if (kind == null) {
            throw new ResponseStatusException(BAD_REQUEST, "Unknown document type.");
        }
        if (file == null || file.isEmpty()) {
            throw new ResponseStatusException(BAD_REQUEST, "The file is empty.");
        }
        if (file.getSize() > maxFileBytes) {
            throw new ResponseStatusException(BAD_REQUEST,
                    "File is larger than " + DataSize.ofBytes(maxFileBytes).toMegabytes() + " MB");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            throw new ResponseStatusException(BAD_REQUEST, "The file could not be read.");
        }
        // The browser's word for the type is not trusted: the bytes must agree.
        String sniffed = FileSniffer.contentType(content);
        if (sniffed == null || !kind.accepts(sniffed)) {
            throw new ResponseStatusException(BAD_REQUEST, kind.wrongTypeMessage());
        }

        Attachment attachment = attachmentService.upload(formToken.getTenantId(), content, sniffed, safeFileName(file.getOriginalFilename()));
        OrderFile orderFile = fileRepository.findByOrderIdAndKind(formToken.getOrderId(), kind)
                .map(existing -> {
                    existing.replace(attachment.getId());
                    return existing;
                })
                .orElseGet(() -> fileRepository.save(new OrderFile(formToken.getTenantId(), formToken.getOrderId(), kind, attachment.getId())));
        return new PublicFormDtos.UploadedFile(attachment.getId(), orderFile.getKind(), attachment.getFileName(),
                attachment.getSizeBytes());
    }

    @Transactional
    public void submit(String token, PublicFormDtos.Submit input) {
        FormToken formToken = open(tokenRepository.lockByTokenHash(hash(token)));
        Map<String, String> fields = input.fields() == null ? Map.of() : input.fields();
        Map<OrderFileKind, String> files = input.files() == null ? Map.of() : input.files();

        LocalDate today = LocalDate.now(LAGOS);
        List<ErrorResponse.FieldError> errors = new ArrayList<>();
        for (NerdFormDefinition.FieldDef field : NerdFormDefinition.FIELDS) {
            NerdFormDefinition.validate(field, fields.get(field.key()), today)
                    .ifPresent(message -> errors.add(new ErrorResponse.FieldError(field.key(), message)));
        }
        Map<OrderFileKind, OrderFile> uploaded = new java.util.EnumMap<>(OrderFileKind.class);
        fileRepository.findAllByOrderId(formToken.getOrderId()).forEach(f -> uploaded.put(f.getKind(), f));
        for (OrderFileKind kind : OrderFileKind.values()) {
            OrderFile file = uploaded.get(kind);
            if (file == null || !Objects.equals(file.getAttachmentId().toString(), files.get(kind))) {
                errors.add(new ErrorResponse.FieldError(kind.name(), "Upload this document"));
            }
        }
        if (!Boolean.TRUE.equals(input.consent())) {
            errors.add(new ErrorResponse.FieldError("consent", "Required"));
        }
        if (!errors.isEmpty()) {
            throw new FormValidationException(errors);
        }

        List<OrderService.Answer> answers = NerdFormDefinition.FIELDS.stream()
                .map(f -> new OrderService.Answer(f.key(), f.label(), f.section(),
                        Objects.toString(fields.get(f.key()), "").trim()))
                .toList();
        complete(formToken, answers);
    }

    /**
     * Simulator only: fills the open form of the order with sample answers
     * and no documents, as if the customer had submitted it.
     */
    @Transactional
    public void submitSample(CustomerOrder order) {
        FormToken formToken = tokenRepository.findFirstByOrderIdOrderByCreatedAtDesc(order.getId())
                .orElseThrow(() -> new ResponseStatusException(BAD_REQUEST, "This order has no form link"));
        if (formToken.isUsed()) {
            return;
        }
        Map<String, String> sample = Map.ofEntries(
                Map.entry("firstName", "Simi"), Map.entry("surname", "Customer"), Map.entry("sex", "Female"),
                Map.entry("dateOfBirth", "2000-05-14"), Map.entry("nin", "12345678901"),
                Map.entry("stateOfOrigin", "Oyo"), Map.entry("email", "simi@example.com"),
                Map.entry("phone", "08000000000"), Map.entry("institution", "University of Ibadan"),
                Map.entry("courseOfStudy", "Economics"), Map.entry("projectTopic", "Sample project topic"));
        List<OrderService.Answer> answers = NerdFormDefinition.FIELDS.stream()
                .filter(f -> sample.containsKey(f.key()))
                .map(f -> new OrderService.Answer(f.key(), f.label(), f.section(), sample.get(f.key())))
                .toList();
        complete(formToken, answers);
    }

    private void complete(FormToken formToken, List<OrderService.Answer> answers) {
        CustomerOrder order = orderRepository.lockByIdAndTenantId(formToken.getOrderId(), formToken.getTenantId())
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "This link is not valid."));
        orderService.replaceAnswers(order, answers);
        order.formSubmitted();
        formToken.markUsed(Instant.now());
        eventPublisher.publishEvent(new OrderChangedEvent(order.getTenantId(), order.getId()));
        eventPublisher.publishEvent(new NerdFormSubmittedEvent(order.getTenantId(), order.getId()));
    }

    private FormToken open(java.util.Optional<FormToken> found) {
        FormToken formToken = found.orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "This link is not valid."));
        if (formToken.isUsed()) {
            throw new ResponseStatusException(GONE, "This form has already been submitted.");
        }
        if (formToken.isExpired(Instant.now())) {
            throw new ResponseStatusException(GONE, "This link has expired.");
        }
        CustomerOrder order = orderService.getEntity(formToken.getTenantId(), formToken.getOrderId());
        if (order.getStatus() == OrderStatus.CANCELLED) {
            throw new ResponseStatusException(GONE, "This order was cancelled.");
        }
        return formToken;
    }

    /** Letters, digits, dot, dash and underscore only: the name ends up in an object key. */
    static String safeFileName(String original) {
        String name = original == null ? "" : original.replaceAll("^.*[/\\\\]", "");
        name = name.replaceAll("[^A-Za-z0-9._-]", "_");
        if (name.isBlank() || name.chars().allMatch(c -> c == '.' || c == '_')) {
            name = "file";
        }
        return name.length() > 100 ? name.substring(name.length() - 100) : name;
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(Objects.toString(token, "").getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
