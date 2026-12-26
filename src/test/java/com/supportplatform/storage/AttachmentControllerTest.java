package com.supportplatform.storage;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ContentDisposition;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Covers storage-domain.md §4, §7: upload, then a presigned URL that actually serves the uploaded bytes back. */
class AttachmentControllerTest extends AbstractStorageIntegrationTest {

    @Autowired
    private AttachmentService attachmentService;

    @Test
    void uploadingThenReadingReturnsAWorkingPresignedUrl() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Storage Co 1", "Storage Owner 1", "storage-owner-1@example.com", "password123");
        byte[] content = "hello attachment".getBytes(StandardCharsets.UTF_8);
        MockMultipartFile file = new MockMultipartFile("file", "note.txt", "text/plain", content);

        String attachmentId = uploadAndExtractId(owner, file);

        String url = mockMvc.perform(get("/api/v1/attachments/" + attachmentId).session(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").exists())
                .andReturn().getResponse().getContentAsString();

        String presignedUrl = objectMapper.readTree(url).get("url").asText();
        HttpResponse<byte[]> response = HttpClient.newHttpClient()
                .send(HttpRequest.newBuilder(URI.create(presignedUrl)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(content);
    }

    @Test
    void theDownloadUrlSavesTheFileUnderItsOwnName() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Storage Co 3", "Storage Owner 3", "storage-owner-3@example.com", "password123");
        byte[] content = "%PDF-1.4 test".getBytes(StandardCharsets.UTF_8);
        String fileName = "Call-up lettér (1).pdf";
        String attachmentId = uploadAndExtractId(owner, new MockMultipartFile("file", fileName, "application/pdf", content));

        HttpResponse<byte[]> response = download(owner, attachmentId);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).isEqualTo(content);
        ContentDisposition disposition = ContentDisposition.parse(response.headers().firstValue("content-disposition").orElseThrow());
        assertThat(disposition.isAttachment()).isTrue();
        assertThat(disposition.getFilename()).isEqualTo(fileName);
    }

    /** WhatsApp gives photos no file name. */
    @Test
    void aFileWithoutANameIsSavedWithOneThatOpens() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Storage Co 4", "Storage Owner 4", "storage-owner-4@example.com", "password123");
        Attachment photo = attachmentService.upload(extractTenantId(owner), "jpeg".getBytes(StandardCharsets.UTF_8), "image/jpeg", null);

        String name = ContentDisposition.parse(download(owner, photo.getId().toString()).headers()
                .firstValue("content-disposition").orElseThrow()).getFilename();

        assertThat(name).matches("photo-[0-9a-f]{8}\\.jpg");
        assertThat(new Attachment(photo.getId(), photo.getTenantId(), "k", "audio/ogg; codecs=opus", " ", 1).getDisplayName())
                .matches("audio-[0-9a-f]{8}\\.ogg");
    }

    private HttpResponse<byte[]> download(MockHttpSession session, String attachmentId) throws Exception {
        String body = mockMvc.perform(get("/api/v1/attachments/" + attachmentId).session(session))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        URI url = URI.create(objectMapper.readTree(body).get("downloadUrl").asText());
        return HttpClient.newHttpClient().send(HttpRequest.newBuilder(url).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    @Test
    void anEmptyFileIsRejected() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Storage Co 2", "Storage Owner 2", "storage-owner-2@example.com", "password123");
        MockMultipartFile empty = new MockMultipartFile("file", "empty.txt", "text/plain", new byte[0]);

        mockMvc.perform(multipart("/api/v1/attachments").file(empty).session(owner))
                .andExpect(status().isBadRequest());
    }

    private String uploadAndExtractId(MockHttpSession session, MockMultipartFile file) throws Exception {
        var result = mockMvc.perform(multipart("/api/v1/attachments").file(file).session(session))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("id").asText();
    }
}
