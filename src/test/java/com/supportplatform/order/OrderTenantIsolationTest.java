package com.supportplatform.order;

import com.supportplatform.bot.AbstractBotIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import tools.jackson.databind.JsonNode;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** One workspace can neither see nor touch another's orders, prices or bank details: always a 404, never a 403. */
class OrderTenantIsolationTest extends AbstractBotIntegrationTest {

    @Test
    void anotherWorkspaceCannotSeeOrActOnAnOrder() throws Exception {
        MockHttpSession a = ritarockWorkspace("iso-a");
        MockHttpSession b = ritarockWorkspace("iso-b");
        startNysc(a, "DIRECT_POSTING");
        tap(a, "loc_lagos_abuja");
        tap(a, "med_no");
        String orderId = acceptAndGiveDetails(a).get("order").get("id").asText();
        image(a);

        mockMvc.perform(get("/api/v1/orders").session(b))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0));
        mockMvc.perform(get("/api/v1/orders/" + orderId).session(b)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/payment/confirm").session(b)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/payment/reject").session(b)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"not yours\"}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/assign").session(b)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":null}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/cancel").session(b)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"not yours\"}"))
                .andExpect(status().isNotFound());

        // A's order is untouched.
        mockMvc.perform(get("/api/v1/orders/" + orderId).session(a)).andExpect(jsonPath("$.status").value("PAYMENT_TO_CHECK"));
    }

    @Test
    void anOrderCannotBeAssignedToSomeoneInAnotherWorkspace() throws Exception {
        MockHttpSession a = ritarockWorkspace("iso-c");
        MockHttpSession b = ritarockWorkspace("iso-d");
        startNysc(a, "DIRECT_POSTING");
        tap(a, "loc_lagos_abuja");
        tap(a, "med_no");
        String orderId = acceptAndGiveDetails(a).get("order").get("id").asText();

        mockMvc.perform(post("/api/v1/orders/" + orderId + "/assign").session(a)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":\"" + extractUserId(b) + "\"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/assign").session(a)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":\"" + extractUserId(a) + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignedUserName").value("Owner iso-c"));
    }

    @Test
    void pricesAndBankDetailsBelongToTheirOwnWorkspace() throws Exception {
        MockHttpSession a = ritarockWorkspace("iso-e");
        MockHttpSession b = registerTenantAndGetSession("Other Co iso-f", "Owner iso-f", "owner-iso-f@ritarock.test", "password123");

        JsonNode aPrices = objectMapper.readTree(mockMvc.perform(get("/api/v1/prices").session(a))
                .andReturn().getResponse().getContentAsString());
        String aPriceId = aPrices.get(0).get("id").asText();

        mockMvc.perform(get("/api/v1/prices").session(b)).andExpect(jsonPath("$.length()").value(0));
        mockMvc.perform(get("/api/v1/payment-details").session(b)).andExpect(status().isNotFound());
        mockMvc.perform(patch("/api/v1/prices/" + aPriceId).session(b).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"service\":\"DIRECT_POSTING\",\"option\":\"Lagos or Abuja\",\"isMedical\":false,\"priceKobo\":100,\"active\":true,\"sortOrder\":1}"))
                .andExpect(status().isNotFound());

        // B's bot, with no prices of its own, sends NERD to a person rather than borrowing A's price.
        reset(b);
        text(b, "hi");
        JsonNode nerd = tap(b, "line_nerd");
        org.assertj.core.api.Assertions.assertThat(nerd.get("state").get("handedOff").asBoolean()).isTrue();

        mockMvc.perform(get("/api/v1/prices").session(a)).andExpect(jsonPath("$[0].priceKobo").value(aPrices.get(0).get("priceKobo").asLong()));
    }
}
