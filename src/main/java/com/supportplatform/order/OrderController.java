package com.supportplatform.order;

import com.supportplatform.auth.AuthenticatedPrincipal;
import com.supportplatform.order.dto.OrderActionRequests;
import com.supportplatform.order.dto.OrderDetailResponse;
import com.supportplatform.order.dto.OrderListResponse;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** The order queue and the staff actions on an order (docs/ritarock-bot.md). Open to every staff role. */
@RestController
@RequestMapping("/api/v1/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    public OrderListResponse list(@AuthenticationPrincipal AuthenticatedPrincipal principal,
                                  @RequestParam(required = false) OrderStatus status,
                                  @RequestParam(required = false) ServiceCode service,
                                  @RequestParam(required = false) String search,
                                  @RequestParam(defaultValue = "0") int page,
                                  @RequestParam(defaultValue = "50") int size) {
        return orderService.list(principal.getTenantId(), status, service, search, page, size);
    }

    @GetMapping("/{orderId}")
    public OrderDetailResponse get(@AuthenticationPrincipal AuthenticatedPrincipal principal, @PathVariable UUID orderId) {
        return orderService.get(principal.getTenantId(), orderId);
    }

    @PostMapping("/{orderId}/payment/confirm")
    public OrderDetailResponse confirmPayment(@AuthenticationPrincipal AuthenticatedPrincipal principal,
                                              @PathVariable UUID orderId) {
        return orderService.confirmPayment(principal.getTenantId(), principal.getUserId(), orderId);
    }

    @PostMapping("/{orderId}/payment/reject")
    public OrderDetailResponse rejectPayment(@AuthenticationPrincipal AuthenticatedPrincipal principal,
                                             @PathVariable UUID orderId,
                                             @Valid @RequestBody OrderActionRequests.Reason request) {
        return orderService.rejectPayment(principal.getTenantId(), principal.getUserId(), orderId, request.reason());
    }

    @PostMapping("/{orderId}/assign")
    public OrderDetailResponse assign(@AuthenticationPrincipal AuthenticatedPrincipal principal, @PathVariable UUID orderId,
                                      @RequestBody OrderActionRequests.Assign request) {
        return orderService.assign(principal.getTenantId(), principal.getUserId(), orderId, request.userId());
    }

    @PostMapping("/{orderId}/status")
    public OrderDetailResponse changeStatus(@AuthenticationPrincipal AuthenticatedPrincipal principal,
                                            @PathVariable UUID orderId,
                                            @Valid @RequestBody OrderActionRequests.ChangeStatus request) {
        return orderService.changeStatus(principal.getTenantId(), principal.getUserId(), orderId, request.status());
    }

    public record PortalPassword(String password) {
    }

    /** Owner and Admin only. POST, not GET: each call is audited, and the answer must not be cached. */
    @PostMapping("/{orderId}/portal-password")
    public ResponseEntity<PortalPassword> portalPassword(@AuthenticationPrincipal AuthenticatedPrincipal principal,
                                                         @PathVariable UUID orderId) {
        String password = orderService.revealPortalPassword(principal.getTenantId(), principal.getUserId(),
                principal.getRole(), orderId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new PortalPassword(password));
    }

    @PostMapping("/{orderId}/cancel")
    public OrderDetailResponse cancel(@AuthenticationPrincipal AuthenticatedPrincipal principal, @PathVariable UUID orderId,
                                      @Valid @RequestBody OrderActionRequests.Reason request) {
        return orderService.cancel(principal.getTenantId(), principal.getUserId(), orderId, request.reason());
    }
}
