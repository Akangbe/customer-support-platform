package com.supportplatform.note;

import com.supportplatform.AbstractIntegrationTest;
import com.supportplatform.user.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;

import java.util.HashMap;
import java.util.Map;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CustomerNoteTest extends AbstractIntegrationTest {

    @Test
    void notesAreSharedByTheTeamNewestFirstWithTheirAuthor() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Note Co 1", "Note Owner", "note-owner-1@example.com", "password123");
        MockHttpSession agent = inviteActivateAndLogin(owner, "note-agent-1@example.com", "Note Agent", UserRole.AGENT, "password123");
        String customerId = createCustomer(owner, "+14155556601", "Customer");
        String conversationId = startConversation(owner, customerId);

        list(owner, customerId).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(0)));

        create(owner, customerId, "  Paid by transfer  ", conversationId).andExpect(status().isCreated())
                .andExpect(jsonPath("$.text").value("Paid by transfer"))
                .andExpect(jsonPath("$.authorName").value("Note Owner"))
                .andExpect(jsonPath("$.createdAt").exists());
        create(agent, customerId, "Waiting for the ID card", null).andExpect(status().isCreated());

        list(agent, customerId).andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].text").value("Waiting for the ID card"))
                .andExpect(jsonPath("$[0].authorName").value("Note Agent"))
                .andExpect(jsonPath("$[1].conversationId").value(conversationId));
    }

    @Test
    void blankTooLongAndMismatchedNotesAreRejected() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Note Co 2", "Owner", "note-owner-2@example.com", "password123");
        String customerId = createCustomer(owner, "+14155556602", "Customer");
        String otherConversation = startConversation(owner, createCustomer(owner, "+14155556603", "Other"));

        create(owner, customerId, "   ", null).andExpect(status().isBadRequest());
        create(owner, customerId, "x".repeat(4001), null).andExpect(status().isBadRequest());
        create(owner, customerId, "wrong chat", otherConversation).andExpect(status().isBadRequest());
        list(owner, customerId).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void anotherTenantCanNeitherReadNorWriteNotes() throws Exception {
        MockHttpSession a = registerTenantAndGetSession("Note Iso A", "A", "note-iso-a@example.com", "password123");
        MockHttpSession b = registerTenantAndGetSession("Note Iso B", "B", "note-iso-b@example.com", "password123");
        String customerId = createCustomer(b, "+14155556604", "B's customer");

        list(a, customerId).andExpect(status().isNotFound());
        create(a, customerId, "intruder", null).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/customers/" + customerId + "/notes")).andExpect(status().isUnauthorized());
    }

    private ResultActions list(MockHttpSession session, String customerId) throws Exception {
        return mockMvc.perform(get("/api/v1/customers/" + customerId + "/notes").session(session));
    }

    private ResultActions create(MockHttpSession session, String customerId, String text, String conversationId) throws Exception {
        Map<String, String> body = new HashMap<>();
        body.put("text", text);
        body.put("conversationId", conversationId);
        return mockMvc.perform(post("/api/v1/customers/" + customerId + "/notes").session(session)
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
    }
}
