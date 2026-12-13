package com.supportplatform.order;

import com.supportplatform.bot.AbstractBotIntegrationTest;
import com.supportplatform.user.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The NYSC form: which questions each service asks, and who can see the portal password, and for how long. */
class NyscFormTest extends AbstractBotIntegrationTest {

    private static final String PASSWORD = " Portal pass-1 ";

    @Autowired
    private JdbcTemplate jdbc;

    private record Form(MockHttpSession owner, String orderId, String token) {
    }

    @Test
    void directPostingAsksForACallUpNumberAndOffersOnlyTheStatesThePriceCovers() throws Exception {
        Form form = order(ritarockWorkspace("nysc-1"), "DIRECT_POSTING", "Kaduna");
        JsonNode info = info(form.token());

        assertThat(keys(info)).containsExactly("fullName", "callUpNumber", "course", "stateOfOrigin", "preferredState",
                "portalEmail", "portalPassword");
        JsonNode preferred = field(info, "preferredState");
        assertThat(preferred.get("defaultValue").asText()).isEqualTo("Kaduna");
        assertThat(preferred.get("options").toString()).contains("Kano").doesNotContain("Lagos").doesNotContain("FCT");
        assertThat(field(info, "portalPassword").get("type").asText()).isEqualTo("password");
    }

    @Test
    void redeploymentAndPpaAskForAStateCode() throws Exception {
        MockHttpSession owner = ritarockWorkspace("nysc-2");
        for (String service : new String[]{"INCAMP_REDEPLOYMENT", "OUTCAMP_REDEPLOYMENT", "INCAMP_PPA_POSTING"}) {
            JsonNode info = info(order(owner, service, "Lagos").token());
            assertThat(keys(info)).contains("stateCode").doesNotContain("callUpNumber");
        }
    }

    @Test
    void aFilledFormIsSavedAndTheBotAsksForPayment() throws Exception {
        Form form = order(ritarockWorkspace("nysc-3"), "DIRECT_POSTING", "Lagos");
        submit(form.token(), answers("Lagos")).andExpect(status().isNoContent());

        JsonNode after = poll(form.owner());
        assertThat(step(after)).isEqualTo("AWAITING_PAYMENT");
        assertThat(said(after)).contains("received your form").contains("₦150,000").contains(ACCOUNT_NUMBER);
        mockMvc.perform(get("/api/v1/orders/" + form.orderId()).session(form.owner()))
                .andExpect(jsonPath("$.formStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$.fields.length()").value(7))
                .andExpect(jsonPath("$.fields[?(@.key == 'callUpNumber')].value").value("NYSC/ABC/2026/1"));

        // The link is spent, and gives nothing back.
        submit(form.token(), answers("Lagos")).andExpect(status().isGone());
        mockMvc.perform(get("/api/v1/public/forms/" + form.token()))
                .andExpect(jsonPath("$.status").value("USED"))
                .andExpect(content().string(not(containsString("Ada Okafor"))));
    }

    @Test
    void missingAnswersStatesOutsideThePriceAndDocumentsAreRefused() throws Exception {
        Form form = order(ritarockWorkspace("nysc-4"), "DIRECT_POSTING", "Kaduna");
        Map<String, String> bad = answers("Lagos"); // quoted the price for other states
        bad.remove("portalPassword");
        bad.put("portalEmail", "ada");
        String body = submit(form.token(), bad).andExpect(status().isBadRequest()).andReturn().getResponse().getContentAsString();

        List<String> wrong = new ArrayList<>();
        objectMapper.readTree(body).get("fieldErrors").forEach(e -> wrong.add(e.get("field").asText()));
        assertThat(wrong).containsExactlyInAnyOrder("preferredState", "portalEmail", "portalPassword");

        mockMvc.perform(multipart("/api/v1/public/forms/" + form.token() + "/files")
                        .file(new MockMultipartFile("file", "a.pdf", "application/pdf", "%PDF-1.4".getBytes()))
                        .param("kind", "PROJECT_PDF"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void onlyOwnerAndAdminSeeThePasswordAndEachLookIsAudited() throws Exception {
        MockHttpSession owner = ritarockWorkspace("nysc-5");
        MockHttpSession agent = inviteActivateAndLogin(owner, "agent-nysc-5@ritarock.test", "Agent Five", UserRole.AGENT, "password123");
        MockHttpSession stranger = ritarockWorkspace("nysc-5b");
        Form form = order(owner, "DIRECT_POSTING", "Lagos");
        String url = "/api/v1/orders/" + form.orderId() + "/portal-password";
        mockMvc.perform(post(url).session(owner)).andExpect(status().isNotFound()); // not filled in yet
        submit(form.token(), answers("Lagos")).andExpect(status().isNoContent());

        for (MockHttpSession staff : new MockHttpSession[]{owner, agent}) {
            mockMvc.perform(get("/api/v1/orders/" + form.orderId()).session(staff))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.fields[?(@.key == 'portalPassword')].secret").value(true))
                    .andExpect(jsonPath("$.fields[?(@.key == 'portalPassword')].value").value(""))
                    .andExpect(content().string(not(containsString("Portal pass"))));
        }
        mockMvc.perform(post(url).session(agent)).andExpect(status().isForbidden());
        mockMvc.perform(post(url).session(stranger)).andExpect(status().isNotFound());
        assertThat(views(form)).isZero();

        mockMvc.perform(post(url).session(owner))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", containsString("no-store")))
                .andExpect(jsonPath("$.password").value(PASSWORD)); // spaces kept: they can be part of it
        assertThat(views(form)).isEqualTo(1);
        assertThat(jdbc.queryForList("SELECT value_encrypted FROM order_field WHERE order_id = ?::uuid", String.class, form.orderId()))
                .noneMatch(v -> v.contains("Portal pass"));
    }

    @Test
    void closingTheOrderDeletesThePasswordButKeepsTheOtherAnswers() throws Exception {
        MockHttpSession owner = ritarockWorkspace("nysc-6");
        Form cancelled = order(owner, "DIRECT_POSTING", "Lagos");
        submit(cancelled.token(), answers("Lagos")).andExpect(status().isNoContent());
        mockMvc.perform(post("/api/v1/orders/" + cancelled.orderId() + "/cancel").session(owner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Changed their mind\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fields.length()").value(6));
        assertPasswordGone(cancelled);

        Form done = order(owner, "OUTCAMP_REDEPLOYMENT", "Lagos");
        submit(done.token(), answers("Lagos")).andExpect(status().isNoContent());
        image(owner);
        mockMvc.perform(post("/api/v1/orders/" + done.orderId() + "/payment/confirm").session(owner)).andExpect(status().isOk());
        for (String next : new String[]{"IN_PROGRESS", "SUBMITTED"}) {
            move(done, next).andExpect(jsonPath("$.fields.length()").value(7)); // still needed
        }
        move(done, "DONE").andExpect(jsonPath("$.fields.length()").value(6));
        assertPasswordGone(done);
    }

    // ---- helpers ----

    private ResultActions move(Form form, String status) throws Exception {
        return mockMvc.perform(post("/api/v1/orders/" + form.orderId() + "/status").session(form.owner())
                .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"" + status + "\"}")).andExpect(status().isOk());
    }

    private void assertPasswordGone(Form form) throws Exception {
        assertThat(jdbc.queryForObject("SELECT count(*) FROM order_field WHERE order_id = ?::uuid AND field_key = 'portalPassword'",
                Long.class, form.orderId())).isZero();
        mockMvc.perform(post("/api/v1/orders/" + form.orderId() + "/portal-password").session(form.owner()))
                .andExpect(status().isNotFound());
    }

    private long views(Form form) {
        return jdbc.queryForObject("SELECT count(*) FROM audit_log WHERE action = 'ORDER_PASSWORD_VIEWED' AND target_id = ?::uuid",
                Long.class, form.orderId());
    }

    private Form order(MockHttpSession owner, String service, String state) throws Exception {
        startNysc(owner, service);
        text(owner, state);
        if (!service.equals("INCAMP_PPA_POSTING")) {
            text(owner, "no");
        }
        JsonNode sent = text(owner, "yes");
        String link = said(sent).lines().filter(l -> l.contains("/f/nysc/")).findFirst().orElseThrow().trim();
        return new Form(owner, sent.get("order").get("id").asText(), link.substring(link.lastIndexOf('/') + 1));
    }

    private JsonNode info(String token) throws Exception {
        return objectMapper.readTree(mockMvc.perform(get("/api/v1/public/forms/" + token)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private static List<String> keys(JsonNode info) {
        List<String> keys = new ArrayList<>();
        info.get("fields").forEach(f -> keys.add(f.get("key").asText()));
        return keys;
    }

    private static JsonNode field(JsonNode info, String key) {
        for (JsonNode f : info.get("fields")) {
            if (f.get("key").asText().equals(key)) {
                return f;
            }
        }
        throw new AssertionError("No field " + key);
    }

    /** Both numbers, so the same answers fit every service; the server keeps only what its form asks for. */
    private static Map<String, String> answers(String preferredState) {
        return new LinkedHashMap<>(Map.of("fullName", "Ada Okafor", "callUpNumber", "NYSC/ABC/2026/1", "stateCode", "LA/26A/0001",
                "course", "Chemistry", "stateOfOrigin", "Oyo", "preferredState", preferredState,
                "portalEmail", "ada@example.com", "portalPassword", PASSWORD));
    }

    private ResultActions submit(String token, Map<String, String> fields) throws Exception {
        return mockMvc.perform(post("/api/v1/public/forms/" + token + "/submit").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(Map.of("fields", fields, "files", Map.of(), "consent", true))));
    }
}
