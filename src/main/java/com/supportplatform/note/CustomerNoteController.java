package com.supportplatform.note;

import com.supportplatform.auth.AuthenticatedPrincipal;
import com.supportplatform.note.dto.CreateNoteRequest;
import com.supportplatform.note.dto.NoteResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Any staff member may read and write notes. Portal clients are refused by the staff rule in SecurityConfig. */
@RestController
@RequestMapping("/api/v1/customers/{customerId}/notes")
public class CustomerNoteController {

    private final CustomerNoteService noteService;

    public CustomerNoteController(CustomerNoteService noteService) {
        this.noteService = noteService;
    }

    @GetMapping
    public List<NoteResponse> list(@AuthenticationPrincipal AuthenticatedPrincipal principal, @PathVariable UUID customerId) {
        return noteService.list(principal.getTenantId(), customerId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public NoteResponse create(@AuthenticationPrincipal AuthenticatedPrincipal principal, @PathVariable UUID customerId,
                               @Valid @RequestBody CreateNoteRequest request) {
        return noteService.create(principal.getTenantId(), customerId, principal.getUserId(), request.text(),
                request.conversationId());
    }
}
