package com.supportplatform.order;

import com.supportplatform.audit.AuditAction;
import com.supportplatform.audit.AuditEvent;
import com.supportplatform.order.dto.PaymentDetailsDto;
import com.supportplatform.order.dto.ServicePriceRequest;
import com.supportplatform.user.UserRole;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/**
 * Prices and bank details the bot quotes from (docs/ritarock-bot.md).
 * Reading is open to the bot and to every staff role; changing them is
 * Owner/Admin only, like the rest of workspace configuration, and audited.
 */
@Service
public class PriceService {

    private final ServicePriceRepository priceRepository;
    private final TenantPaymentDetailsRepository paymentDetailsRepository;
    private final ApplicationEventPublisher eventPublisher;

    public PriceService(ServicePriceRepository priceRepository, TenantPaymentDetailsRepository paymentDetailsRepository,
                        ApplicationEventPublisher eventPublisher) {
        this.priceRepository = priceRepository;
        this.paymentDetailsRepository = paymentDetailsRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional(readOnly = true)
    public List<ServicePrice> list(UUID tenantId, UserRole actingRole) {
        requireOwnerOrAdmin(actingRole);
        return priceRepository.findAllByTenantIdOrderBySortOrderAsc(tenantId);
    }

    /** The active prices for one service, in display order: what the bot offers. */
    @Transactional(readOnly = true)
    public List<ServicePrice> activeFor(UUID tenantId, ServiceCode service) {
        return priceRepository.findAllByTenantIdAndServiceAndActiveTrueOrderBySortOrderAsc(tenantId, service);
    }

    /**
     * The price for a choice. A medical-professional price has no place
     * ({@code option} null), so one row covers every state.
     */
    @Transactional(readOnly = true)
    public Optional<ServicePrice> findActive(UUID tenantId, ServiceCode service, String option, boolean medical) {
        return activeFor(tenantId, service).stream()
                .filter(p -> p.isMedical() == medical)
                .filter(p -> medical || p.getOption() == null || p.getOption().equalsIgnoreCase(Objects.toString(option, "")))
                .findFirst();
    }

    @Transactional
    public ServicePrice create(UUID tenantId, UUID actorUserId, UserRole actingRole, ServicePriceRequest request) {
        requireOwnerOrAdmin(actingRole);
        ServicePrice price = new ServicePrice(tenantId, request.service(), request.option(), request.isMedical(),
                request.priceKobo(), request.active(), request.sortOrder());
        price = saveUnique(price);
        audit(tenantId, actorUserId, price.getId(), "Added price " + describe(price));
        return price;
    }

    @Transactional
    public ServicePrice update(UUID tenantId, UUID actorUserId, UserRole actingRole, UUID priceId, ServicePriceRequest request) {
        requireOwnerOrAdmin(actingRole);
        ServicePrice price = priceRepository.findByIdAndTenantId(priceId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "Price not found"));
        String before = describe(price);
        price.update(request.service(), request.option(), request.isMedical(), request.priceKobo(), request.active(),
                request.sortOrder());
        price = saveUnique(price);
        audit(tenantId, actorUserId, price.getId(), "Changed price " + before + " to " + describe(price));
        return price;
    }

    @Transactional(readOnly = true)
    public Optional<TenantPaymentDetails> paymentDetails(UUID tenantId) {
        return paymentDetailsRepository.findById(tenantId);
    }

    @Transactional(readOnly = true)
    public TenantPaymentDetails getPaymentDetails(UUID tenantId, UserRole actingRole) {
        requireOwnerOrAdmin(actingRole);
        return paymentDetails(tenantId)
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND, "No bank details yet"));
    }

    @Transactional
    public TenantPaymentDetails updatePaymentDetails(UUID tenantId, UUID actorUserId, UserRole actingRole, PaymentDetailsDto request) {
        requireOwnerOrAdmin(actingRole);
        TenantPaymentDetails details = paymentDetailsRepository.findById(tenantId)
                .map(existing -> {
                    existing.update(request.accountName(), request.accountNumber(), request.bankName());
                    return existing;
                })
                .orElseGet(() -> paymentDetailsRepository.save(
                        new TenantPaymentDetails(tenantId, request.accountName(), request.accountNumber(), request.bankName())));
        eventPublisher.publishEvent(new AuditEvent(tenantId, actorUserId, AuditAction.PAYMENT_DETAILS_CHANGED,
                "TENANT", tenantId, "Bank details set to " + details.getAccountName() + ", " + details.getAccountNumber()
                + ", " + details.getBankName()));
        return details;
    }

    private ServicePrice saveUnique(ServicePrice price) {
        try {
            return priceRepository.saveAndFlush(price);
        } catch (DataIntegrityViolationException duplicate) {
            throw new ResponseStatusException(CONFLICT, "A price for this service and option already exists");
        }
    }

    private void audit(UUID tenantId, UUID actorUserId, UUID priceId, String detail) {
        eventPublisher.publishEvent(new AuditEvent(tenantId, actorUserId, AuditAction.PRICE_CHANGED, "SERVICE_PRICE", priceId, detail));
    }

    private static String describe(ServicePrice price) {
        String choice = price.isMedical() ? "medical professionals" : Objects.toString(price.getOption(), "any");
        return price.getService().getLabel() + " (" + choice + "): " + Naira.format(price.getPriceKobo())
                + (price.isActive() ? "" : ", off");
    }

    static void requireOwnerOrAdmin(UserRole actingRole) {
        if (actingRole != UserRole.OWNER && actingRole != UserRole.ADMIN) {
            throw new AccessDeniedException("Only Owner or Admin can change prices and bank details");
        }
    }
}
