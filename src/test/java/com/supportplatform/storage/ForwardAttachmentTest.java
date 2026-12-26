package com.supportplatform.storage;

import com.supportplatform.message.MessageService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sending a file from one chat to another (storage-domain.md §7). */
class ForwardAttachmentTest extends AbstractStorageIntegrationTest {

    private static final byte[] CONTENT = "%PDF-1.4 forwarded".getBytes(StandardCharsets.UTF_8);

    @Autowired
    private AttachmentService attachmentService;
    @Autowired
    private AttachmentRepository attachmentRepository;
    @Autowired
    private MessageService messageService;

    @Test
    void theSameFileCanBeForwardedMoreThanOnceAndTheOriginalStays() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Forward Co 1", "Owner", "forward-1@example.com", "password123");
        String from = openChat(owner, "+14155557701");
        String to = openChat(owner, "+14155557702");
        Attachment original = received(owner, from);

        for (int i = 0; i < 2; i++) {
            forward(owner, to, original.getId()).andExpect(status().isCreated())
                    .andExpect(jsonPath("$.direction").value("OUTBOUND"))
                    .andExpect(jsonPath("$.body").value(""))
                    .andExpect(jsonPath("$.attachment.fileName").value("Call-up lettér (1).pdf"))
                    .andExpect(jsonPath("$.attachment.contentType").value("application/pdf"))
                    .andExpect(jsonPath("$.attachment.sizeBytes").value(CONTENT.length));
        }

        JsonNode sent = messages(owner, to).get("content").get(1);
        assertThat(sent.get("attachmentId").asText()).isNotEqualTo(original.getId().toString());
        assertThat(download(owner, sent.get("attachmentId").asText())).isEqualTo(CONTENT);
        assertThat(messages(owner, from).get("content").get(1).get("attachmentId").asText()).isEqualTo(original.getId().toString());
    }

    @Test
    void aClosedWindowOrAClosedChatIsRefusedAndNothingIsCopied() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Forward Co 2", "Owner", "forward-2@example.com", "password123");
        Attachment original = received(owner, openChat(owner, "+14155557703"));
        String neverWrote = startConversation(owner, createCustomer(owner, "+14155557704", "Never wrote"));
        String closed = openChat(owner, "+14155557705");
        mockMvc.perform(post("/api/v1/conversations/" + closed + "/close").session(owner)).andExpect(status().isOk());
        long before = attachmentRepository.count();

        forward(owner, neverWrote, original.getId()).andExpect(status().isConflict());
        forward(owner, closed, original.getId()).andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/conversations/" + neverWrote + "/messages/forward").session(owner)
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());

        assertThat(attachmentRepository.count()).isEqualTo(before);
    }

    @Test
    void anotherTenantsFileOrChatIsNotFound() throws Exception {
        MockHttpSession a = registerTenantAndGetSession("Forward Iso A", "A", "forward-iso-a@example.com", "password123");
        MockHttpSession b = registerTenantAndGetSession("Forward Iso B", "B", "forward-iso-b@example.com", "password123");
        String chatA = openChat(a, "+14155557706");
        String chatB = openChat(b, "+14155557707");
        Attachment fileB = received(b, chatB);

        forward(a, chatA, fileB.getId()).andExpect(status().isNotFound());
        forward(b, chatA, fileB.getId()).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/conversations/" + chatA + "/messages").session(a)).andExpect(jsonPath("$.content", hasSize(1)));
    }

    /** A chat whose customer has just written, so the 24-hour window is open. */
    private String openChat(MockHttpSession session, String phone) throws Exception {
        String conversationId = startConversation(session, createCustomer(session, phone, "Customer"));
        messageService.recordInbound(extractTenantId(session), UUID.fromString(conversationId), "wamid." + UUID.randomUUID(), "hi");
        return conversationId;
    }

    /** A file the customer sent, with a caption. */
    private Attachment received(MockHttpSession session, String conversationId) {
        UUID tenantId = extractTenantId(session);
        Attachment attachment = attachmentService.upload(tenantId, CONTENT, "application/pdf", "Call-up lettér (1).pdf");
        var message = messageService.recordInbound(tenantId, UUID.fromString(conversationId), "wamid." + UUID.randomUUID(), "private caption");
        attachment.linkToMessage(message.getId());
        return attachmentRepository.save(attachment);
    }

    private ResultActions forward(MockHttpSession session, String conversationId, UUID attachmentId) throws Exception {
        return mockMvc.perform(post("/api/v1/conversations/" + conversationId + "/messages/forward").session(session)
                .contentType(MediaType.APPLICATION_JSON).content("{\"attachmentId\":\"" + attachmentId + "\"}"));
    }

    private JsonNode messages(MockHttpSession session, String conversationId) throws Exception {
        return objectMapper.readTree(mockMvc.perform(get("/api/v1/conversations/" + conversationId + "/messages?sort=createdAt,asc")
                .session(session)).andReturn().getResponse().getContentAsString());
    }

    private byte[] download(MockHttpSession session, String attachmentId) throws Exception {
        String body = mockMvc.perform(get("/api/v1/attachments/" + attachmentId).session(session)).andReturn().getResponse().getContentAsString();
        URI url = URI.create(objectMapper.readTree(body).get("downloadUrl").asText());
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(url).GET().build(), HttpResponse.BodyHandlers.ofByteArray()).body();
    }
}
