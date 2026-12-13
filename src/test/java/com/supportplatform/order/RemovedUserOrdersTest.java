package com.supportplatform.order;

import com.supportplatform.bot.AbstractBotIntegrationTest;
import com.supportplatform.user.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class RemovedUserOrdersTest extends AbstractBotIntegrationTest {

    @Test
    void anOpenOrderIsUnassignedAndAClosedOneKeepsWhoHandledIt() throws Exception {
        MockHttpSession owner = ritarockWorkspace("removed-user");
        String agentId = extractUserId(inviteActivateAndLogin(owner, "agent-removed-user@ritarock.test", "Gone Agent",
                UserRole.AGENT, "agent-password123"));
        String closed = assignedOrder(owner, agentId);
        mockMvc.perform(post("/api/v1/orders/" + closed + "/cancel").session(owner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"changed their mind\"}"))
                .andExpect(status().isOk());
        String open = assignedOrder(owner, agentId);

        mockMvc.perform(post("/api/v1/users/" + agentId + "/remove").session(owner)).andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/orders/" + open).session(owner)).andExpect(jsonPath("$.assignedUserId").isEmpty());
        mockMvc.perform(get("/api/v1/orders/" + closed).session(owner)).andExpect(jsonPath("$.assignedUserName").value("Gone Agent"));
    }

    private String assignedOrder(MockHttpSession owner, String agentId) throws Exception {
        startNysc(owner, "DIRECT_POSTING");
        tap(owner, "loc_lagos_abuja");
        tap(owner, "med_no");
        String orderId = acceptAndGiveDetails(owner).get("order").get("id").asText();
        mockMvc.perform(post("/api/v1/orders/" + orderId + "/assign").session(owner)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"userId\":\"" + agentId + "\"}"))
                .andExpect(status().isOk());
        return orderId;
    }
}
