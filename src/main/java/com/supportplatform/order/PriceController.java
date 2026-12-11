package com.supportplatform.order;

import com.supportplatform.auth.AuthenticatedPrincipal;
import com.supportplatform.order.dto.PaymentDetailsDto;
import com.supportplatform.order.dto.ServicePriceRequest;
import com.supportplatform.order.dto.ServicePriceResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Prices and bank details, Owner/Admin only. Updates are PATCH, the verb the
 * frontend's proxy forwards; each takes the whole object, not a partial one.
 */
@RestController
public class PriceController {

    private final PriceService priceService;

    public PriceController(PriceService priceService) {
        this.priceService = priceService;
    }

    @GetMapping("/api/v1/prices")
    public List<ServicePriceResponse> list(@AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return priceService.list(principal.getTenantId(), principal.getRole()).stream().map(ServicePriceResponse::from).toList();
    }

    @PostMapping("/api/v1/prices")
    @ResponseStatus(HttpStatus.CREATED)
    public ServicePriceResponse create(@AuthenticationPrincipal AuthenticatedPrincipal principal,
                                       @Valid @RequestBody ServicePriceRequest request) {
        return ServicePriceResponse.from(priceService.create(principal.getTenantId(), principal.getUserId(),
                principal.getRole(), request));
    }

    @PatchMapping("/api/v1/prices/{priceId}")
    public ServicePriceResponse update(@AuthenticationPrincipal AuthenticatedPrincipal principal, @PathVariable UUID priceId,
                                       @Valid @RequestBody ServicePriceRequest request) {
        return ServicePriceResponse.from(priceService.update(principal.getTenantId(), principal.getUserId(),
                principal.getRole(), priceId, request));
    }

    @GetMapping("/api/v1/payment-details")
    public PaymentDetailsDto getPaymentDetails(@AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return PaymentDetailsDto.from(priceService.getPaymentDetails(principal.getTenantId(), principal.getRole()));
    }

    @PatchMapping("/api/v1/payment-details")
    public PaymentDetailsDto updatePaymentDetails(@AuthenticationPrincipal AuthenticatedPrincipal principal,
                                                  @Valid @RequestBody PaymentDetailsDto request) {
        return PaymentDetailsDto.from(priceService.updatePaymentDetails(principal.getTenantId(), principal.getUserId(),
                principal.getRole(), request));
    }
}
