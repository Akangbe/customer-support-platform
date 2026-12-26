package com.supportplatform.note;

import com.supportplatform.conversation.Conversation;
import com.supportplatform.conversation.ConversationService;
import com.supportplatform.customer.CustomerService;
import com.supportplatform.note.dto.NoteResponse;
import com.supportplatform.user.User;
import com.supportplatform.user.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

/** Tenant scoping goes through {@link CustomerService#getWithinTenant}: another tenant's customer is a 404. */
@Service
public class CustomerNoteService {

    private final CustomerNoteRepository noteRepository;
    private final CustomerService customerService;
    private final ConversationService conversationService;
    private final UserRepository userRepository;

    public CustomerNoteService(CustomerNoteRepository noteRepository, CustomerService customerService,
                               ConversationService conversationService, UserRepository userRepository) {
        this.noteRepository = noteRepository;
        this.customerService = customerService;
        this.conversationService = conversationService;
        this.userRepository = userRepository;
    }

    /** Newest first. */
    @Transactional(readOnly = true)
    public List<NoteResponse> list(UUID tenantId, UUID customerId) {
        customerService.getWithinTenant(tenantId, customerId);
        List<CustomerNote> notes = noteRepository.findAllByTenantIdAndCustomerIdOrderByCreatedAtDesc(tenantId, customerId);
        List<UUID> authorIds = notes.stream().map(CustomerNote::getAuthorId).distinct().toList();
        Map<UUID, String> names = userRepository.findAllById(authorIds).stream()
                .collect(Collectors.toMap(User::getId, User::getName));
        return notes.stream().map(note -> NoteResponse.from(note, names.get(note.getAuthorId()))).toList();
    }

    @Transactional
    public NoteResponse create(UUID tenantId, UUID customerId, UUID authorId, String text, UUID conversationId) {
        customerService.getWithinTenant(tenantId, customerId);
        if (conversationId != null) {
            Conversation conversation = conversationService.getWithinTenant(tenantId, conversationId);
            if (!conversation.getCustomerId().equals(customerId)) {
                throw new ResponseStatusException(BAD_REQUEST, "That conversation belongs to another customer");
            }
        }
        CustomerNote note = noteRepository.save(new CustomerNote(tenantId, customerId, conversationId, authorId, text.strip()));
        String authorName = userRepository.findById(authorId).map(User::getName).orElse(null);
        return NoteResponse.from(note, authorName);
    }
}
