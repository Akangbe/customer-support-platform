package com.supportplatform.order;

import com.supportplatform.bot.AbstractBotIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The NERD web form: a single-use, seven-day link, and the server-side checks. The bot now takes these
 * details in the chat (NerdChatFormTest) and sends no new links; links already sent must keep working.
 */
class NerdFormTest extends AbstractBotIntegrationTest {

    private static final byte[] PDF = "%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0, 0x10, 'J', 'F', 'I', 'F', 0};
    private static final byte[] EXE = {'M', 'Z', (byte) 0x90, 0, 3, 0, 0, 0};

    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PublicFormService formService;
    @Autowired
    private OrderService orderService;

    private record Nerd(MockHttpSession owner, String orderId, String token) {
    }

    @Test
    void theNerdPathCreatesAnOrderAndAWorkingLink() throws Exception {
        Nerd nerd = nerdOrder("nerd-1");

        mockMvc.perform(get("/api/v1/public/forms/" + nerd.token()))   // no session: the token is enough
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.serviceLabel").value("NERD registration"))
                .andExpect(jsonPath("$.priceKobo").value(1_200_000))
                .andExpect(jsonPath("$.maxFileSizeBytes").value(25L * 1024 * 1024));
        mockMvc.perform(get("/api/v1/orders/" + nerd.orderId()).session(nerd.owner()))
                .andExpect(jsonPath("$.status").value("AWAITING_PAYMENT"))
                .andExpect(jsonPath("$.formStatus").value("SENT"));

        // Only the hash is stored, never the token itself.
        assertThat(jdbc.queryForObject("SELECT count(*) FROM form_token WHERE token_hash = ?", Long.class, nerd.token())).isZero();
        mockMvc.perform(get("/api/v1/public/forms/" + "A".repeat(43))).andExpect(status().isNotFound());
    }

    @Test
    void aCompleteFormIsAcceptedOnceAndTheBotAsksForPayment() throws Exception {
        Nerd nerd = nerdOrder("nerd-2");
        Map<OrderFileKind, String> files = uploadAll(nerd.token());

        submit(nerd.token(), validFields(), files, true).andExpect(status().isNoContent());

        JsonNode after = poll(nerd.owner());
        assertThat(said(after)).contains("received your form").contains("₦12,000").contains(ACCOUNT_NUMBER);
        assertThat(step(after)).isEqualTo("AWAITING_PAYMENT");
        mockMvc.perform(get("/api/v1/orders/" + nerd.orderId()).session(nerd.owner()))
                .andExpect(jsonPath("$.formStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$.fields.length()").value(38))
                .andExpect(jsonPath("$.fields[?(@.key == 'nin')].value").value("12345678901"))
                .andExpect(jsonPath("$.files.length()").value(5));

        // Used: a second submit or upload is refused, and the link says so.
        submit(nerd.token(), validFields(), files, true).andExpect(status().isGone());
        upload(nerd.token(), OrderFileKind.PROJECT_PDF, PDF, "again.pdf").andExpect(status().isGone());
        mockMvc.perform(get("/api/v1/public/forms/" + nerd.token())).andExpect(jsonPath("$.status").value("USED"));
    }

    @Test
    void theFormShowsTheBotsDisplayNameWhenOneIsSet() throws Exception {
        Nerd nerd = nerdOrder("nerd-name");
        mockMvc.perform(get("/api/v1/public/forms/" + nerd.token()))
                .andExpect(jsonPath("$.tenantName").value("RitaRock nerd-name"));

        jdbc.update("UPDATE tenant SET bot_display_name = 'RitaRock EduConsult' WHERE id = ?", extractTenantId(nerd.owner()));

        mockMvc.perform(get("/api/v1/public/forms/" + nerd.token()))
                .andExpect(jsonPath("$.tenantName").value("RitaRock EduConsult"));
    }

    @Test
    void anExpiredLinkIsRefused() throws Exception {
        Nerd nerd = nerdOrder("nerd-3");
        jdbc.update("UPDATE form_token SET expires_at = now() - interval '1 minute' WHERE order_id = ?::uuid", nerd.orderId());

        mockMvc.perform(get("/api/v1/public/forms/" + nerd.token())).andExpect(jsonPath("$.status").value("EXPIRED"));
        upload(nerd.token(), OrderFileKind.PROJECT_PDF, PDF, "p.pdf").andExpect(status().isGone());
        submit(nerd.token(), validFields(), Map.of(), true).andExpect(status().isGone());
        mockMvc.perform(get("/api/v1/orders/" + nerd.orderId()).session(nerd.owner()))
                .andExpect(jsonPath("$.formStatus").value("EXPIRED"));
    }

    @Test
    void badAnswersAndMissingDocumentsAreRefusedFieldByField() throws Exception {
        Nerd nerd = nerdOrder("nerd-4");
        Map<String, String> fields = validFields();
        fields.put("nin", "1234567890");            // 10 digits
        fields.put("phone", "0803123456");          // too short
        fields.put("nokPhone", "+44 7700 900123");  // not Nigerian
        fields.put("email", "bisi@example");        // no dot
        fields.put("dateOfBirth", "2999-01-01");    // in the future
        fields.put("stateOfOrigin", "Atlantis");
        fields.remove("surname");

        JsonNode errors = objectMapper.readTree(submit(nerd.token(), fields, Map.of(), false)
                .andExpect(status().isBadRequest())
                .andReturn().getResponse().getContentAsString()).get("fieldErrors");
        Map<String, String> byField = new LinkedHashMap<>();
        errors.forEach(e -> byField.put(e.get("field").asText(), e.get("message").asText()));

        assertThat(byField).containsEntry("nin", "NIN must be exactly 11 digits")
                .containsKeys("phone", "nokPhone", "email", "dateOfBirth", "stateOfOrigin", "consent")
                .containsEntry("surname", "Required");
        for (OrderFileKind kind : OrderFileKind.values()) {
            assertThat(byField).containsEntry(kind.name(), "Upload this document");
        }
        // Nothing was saved.
        mockMvc.perform(get("/api/v1/orders/" + nerd.orderId()).session(nerd.owner()))
                .andExpect(jsonPath("$.formStatus").value("SENT"))
                .andExpect(jsonPath("$.fields.length()").value(0));
    }

    @Test
    void filesAreCheckedByTheirContentNotTheirName() throws Exception {
        Nerd nerd = nerdOrder("nerd-5");

        upload(nerd.token(), OrderFileKind.PASSPORT_PHOTO, EXE, "photo.jpg").andExpect(status().isBadRequest());
        upload(nerd.token(), OrderFileKind.PASSPORT_PHOTO, PDF, "photo.pdf").andExpect(status().isBadRequest());
        upload(nerd.token(), OrderFileKind.PROJECT_PDF, JPEG, "project.pdf").andExpect(status().isBadRequest());
        upload(nerd.token(), OrderFileKind.PROJECT_PDF, new byte[0], "empty.pdf").andExpect(status().isBadRequest());
        mockMvc.perform(multipart("/api/v1/public/forms/" + nerd.token() + "/files")
                        .file(new MockMultipartFile("file", "x.pdf", "application/pdf", PDF)).param("kind", "SELFIE"))
                .andExpect(status().isBadRequest());

        upload(nerd.token(), OrderFileKind.PASSPORT_PHOTO, JPEG, "../../etc/my photo.jpg")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.fileName").value("my_photo.jpg"));
        // A second file for the same document replaces the first.
        upload(nerd.token(), OrderFileKind.PASSPORT_PHOTO, JPEG, "better.jpg").andExpect(status().isCreated());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM order_file WHERE order_id = ?::uuid", Long.class, nerd.orderId()))
                .isEqualTo(1);
    }

    @Test
    void aCancelledOrdersLinkStopsWorking() throws Exception {
        Nerd nerd = nerdOrder("nerd-6");
        mockMvc.perform(post("/api/v1/orders/" + nerd.orderId() + "/cancel").session(nerd.owner())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Duplicate order\"}"))
                .andExpect(status().isOk());

        upload(nerd.token(), OrderFileKind.PROJECT_PDF, PDF, "p.pdf").andExpect(status().isGone());
    }

    // ---- helpers ----

    private Nerd nerdOrder(String key) throws Exception {
        MockHttpSession owner = ritarockWorkspace(key);
        reset(owner);
        text(owner, "hi");
        JsonNode quote = tap(owner, "line_nerd");
        assertThat(said(quote)).contains("₦12,000");
        JsonNode sent = tap(owner, "nerd_yes");
        assertThat(step(sent)).isEqualTo("NERD_FORM_SENT");
        String orderId = sent.get("order").get("id").asText();
        String link = formService.issueLink(orderService.getEntity(extractTenantId(owner), UUID.fromString(orderId)));
        return new Nerd(owner, orderId, link.substring(link.lastIndexOf('/') + 1));
    }

    private ResultActions upload(String token, OrderFileKind kind, byte[] content, String name) throws Exception {
        return mockMvc.perform(multipart("/api/v1/public/forms/" + token + "/files")
                .file(new MockMultipartFile("file", name, "application/octet-stream", content))
                .param("kind", kind.name()));
    }

    private Map<OrderFileKind, String> uploadAll(String token) throws Exception {
        Map<OrderFileKind, String> ids = new EnumMap<>(OrderFileKind.class);
        for (OrderFileKind kind : OrderFileKind.values()) {
            boolean image = kind == OrderFileKind.PASSPORT_PHOTO || kind == OrderFileKind.NIN_PICTURE;
            String body = upload(token, kind, image ? JPEG : PDF, kind.name().toLowerCase() + (image ? ".jpg" : ".pdf"))
                    .andExpect(status().isCreated())
                    .andReturn().getResponse().getContentAsString();
            ids.put(kind, objectMapper.readTree(body).get("id").asText());
        }
        return ids;
    }

    private ResultActions submit(String token, Map<String, String> fields, Map<OrderFileKind, String> files, boolean consent)
            throws Exception {
        Map<String, Object> body = Map.of("fields", fields, "files", files, "consent", consent);
        return mockMvc.perform(post("/api/v1/public/forms/" + token + "/submit")
                .contentType(MediaType.APPLICATION_JSON).content(objectMapper.writeValueAsString(body)));
    }

    /** All 38 answers, valid. */
    static Map<String, String> validFields() {
        Map<String, String> f = new LinkedHashMap<>(Map.ofEntries(
                Map.entry("title", "Miss"), Map.entry("firstName", "Bisi"), Map.entry("middleName", "Ade"),
                Map.entry("surname", "Bello"), Map.entry("sex", "Female"), Map.entry("dateOfBirth", "2001-03-09"),
                Map.entry("maritalStatus", "Single"), Map.entry("nin", "12345678901"), Map.entry("nationality", "Nigerian"),
                Map.entry("stateOfOrigin", "Oyo"), Map.entry("lga", "Ibadan North"), Map.entry("residentialAddress", "1 Ring Road"),
                Map.entry("townCity", "Ibadan"), Map.entry("email", "bisi@example.com"), Map.entry("phone", "08031234567"),
                Map.entry("nokName", "Tola Bello"), Map.entry("nokPhone", "+2348039876543"), Map.entry("nokEmail", "tola@example.com"),
                Map.entry("institution", "University of Ibadan"), Map.entry("faculty", "Science"), Map.entry("department", "Chemistry"),
                Map.entry("programmeCategory", "Undergraduate"), Map.entry("programmeType", "Full time"),
                Map.entry("matricNumber", "UI/2019/123"), Map.entry("courseOfStudy", "Chemistry"),
                Map.entry("projectTopic", "Water quality in Ibadan")));
        for (String p : new String[]{"sup", "hod"}) {
            f.put(p + "Title", "Dr");
            f.put(p + "FirstName", "Kemi");
            f.put(p + "MiddleName", "A");
            f.put(p + "Surname", "Ojo");
            f.put(p + "Phone", "0803 000 0000");
            f.put(p + "Email", p + "@example.com");
        }
        assertThat(f).hasSize(38);
        return f;
    }
}
