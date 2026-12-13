package com.supportplatform.push;

import com.supportplatform.auth.AuthenticatedPrincipal;
import com.supportplatform.push.dto.PushConfigResponse;
import com.supportplatform.push.dto.PushDeviceResponse;
import com.supportplatform.push.dto.SubscribeRequest;
import com.supportplatform.push.dto.UnsubscribeRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Staff push notifications (docs/push-notifications.md). Not to be confused
 * with {@code /api/v1/notifications/send}, which sends WhatsApp messages to
 * customers. CLIENT users are refused by the staff rule in SecurityConfig.
 */
@RestController
@RequestMapping("/api/v1/push")
public class PushController {

    private final PushDeviceService service;
    private final PushTransport transport;

    public PushController(PushDeviceService service, PushTransport transport) {
        this.service = service;
        this.transport = transport;
    }

    @GetMapping("/config")
    public PushConfigResponse config() {
        return new PushConfigResponse(transport.isEnabled(), transport.publicKey());
    }

    @PostMapping("/subscribe")
    public PushDeviceResponse subscribe(@AuthenticationPrincipal AuthenticatedPrincipal me,
                                        @Valid @RequestBody SubscribeRequest request) {
        return PushDeviceResponse.from(service.subscribe(me.getTenantId(), me.getUserId(), request));
    }

    @PostMapping("/unsubscribe")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unsubscribe(@AuthenticationPrincipal AuthenticatedPrincipal me, @Valid @RequestBody UnsubscribeRequest request) {
        service.unsubscribe(me.getTenantId(), me.getUserId(), request.endpoint());
    }

    @GetMapping("/devices")
    public List<PushDeviceResponse> devices(@AuthenticationPrincipal AuthenticatedPrincipal me) {
        return service.devices(me.getTenantId(), me.getUserId()).stream().map(PushDeviceResponse::from).toList();
    }

    @PostMapping("/devices/{id}/remove")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void remove(@AuthenticationPrincipal AuthenticatedPrincipal me, @PathVariable UUID id) {
        service.remove(me.getTenantId(), me.getUserId(), id);
    }

    @GetMapping("/preferences")
    public PushChoices preferences(@AuthenticationPrincipal AuthenticatedPrincipal me) {
        return service.choices(me.getUserId());
    }

    @PatchMapping("/preferences")
    public PushChoices updatePreferences(@AuthenticationPrincipal AuthenticatedPrincipal me, @Valid @RequestBody PushChoices choices) {
        return service.choose(me.getTenantId(), me.getUserId(), choices);
    }

    @PostMapping("/test")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void test(@AuthenticationPrincipal AuthenticatedPrincipal me) {
        service.sendTest(me.getTenantId(), me.getUserId());
    }
}
