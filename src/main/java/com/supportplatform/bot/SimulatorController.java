package com.supportplatform.bot;

import com.supportplatform.auth.AuthenticatedPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Chat with the bot as a pretend customer, without WhatsApp. Owner/Admin only. */
@RestController
@RequestMapping("/api/v1/simulator")
public class SimulatorController {

    private final SimulatorService simulatorService;

    public SimulatorController(SimulatorService simulatorService) {
        this.simulatorService = simulatorService;
    }

    @PostMapping("/message")
    public SimulatorService.Response message(@AuthenticationPrincipal AuthenticatedPrincipal principal,
                                             @RequestBody SimulatorService.Input input) {
        return simulatorService.send(principal.getTenantId(), principal.getRole(), input);
    }

    @PostMapping("/reset")
    public SimulatorService.Response reset(@AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return simulatorService.reset(principal.getTenantId(), principal.getRole());
    }

    /** Bot messages sent since the last call, e.g. after staff confirmed a payment. */
    @GetMapping
    public SimulatorService.Response poll(@AuthenticationPrincipal AuthenticatedPrincipal principal) {
        return simulatorService.poll(principal.getTenantId(), principal.getRole());
    }
}
