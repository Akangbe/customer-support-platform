package com.supportplatform.bot;

import com.supportplatform.auth.AuthenticatedPrincipal;
import com.supportplatform.order.ServicePriceRepository;
import com.supportplatform.tenant.TenantRepository;
import com.supportplatform.tenant.Tenant;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Whether this workspace uses the ordering bot (docs/ritarock-bot.md), so the
 * app shows Orders, the simulator and Prices only where they mean something.
 *
 * <p>{@code configured}: the workspace has at least one price, so orders,
 * prices and the simulator are in use. {@code enabled}: the bot also answers
 * real WhatsApp messages. A workspace is set up and checked in the simulator
 * first, then switched on.
 */
@RestController
public class BotStatusController {

    public record BotStatus(boolean enabled, boolean configured) {
    }

    private final TenantRepository tenantRepository;
    private final ServicePriceRepository priceRepository;

    public BotStatusController(TenantRepository tenantRepository, ServicePriceRepository priceRepository) {
        this.tenantRepository = tenantRepository;
        this.priceRepository = priceRepository;
    }

    @GetMapping("/api/v1/bot/status")
    @Transactional(readOnly = true)
    public BotStatus status(@AuthenticationPrincipal AuthenticatedPrincipal principal) {
        boolean enabled = tenantRepository.findById(principal.getTenantId()).map(Tenant::isBotEnabled).orElse(false);
        return new BotStatus(enabled, enabled || priceRepository.existsByTenantId(principal.getTenantId()));
    }
}
