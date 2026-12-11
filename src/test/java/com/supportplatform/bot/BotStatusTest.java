package com.supportplatform.bot;

import com.supportplatform.user.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The app shows Orders, the simulator and Prices only to workspaces that use the bot. */
class BotStatusTest extends AbstractBotIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void aWorkspaceWithoutPricesDoesNotUseTheBot() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Plain Co", "Plain Owner", "owner-plain@status.test", "password123");

        mockMvc.perform(get("/api/v1/bot/status").session(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.configured").value(false));
    }

    @Test
    void pricesMakeItConfiguredAndTheSwitchMakesItEnabledForEveryStaffRole() throws Exception {
        MockHttpSession owner = ritarockWorkspace("status-1");
        MockHttpSession agent = inviteActivateAndLogin(owner, "agent-status-1@ritarock.test", "Agent Status", UserRole.AGENT, "password123");

        mockMvc.perform(get("/api/v1/bot/status").session(agent))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled").value(false))
                .andExpect(jsonPath("$.configured").value(true));

        jdbc.update("UPDATE tenant SET bot_enabled = TRUE WHERE id = ?", extractTenantId(owner));

        mockMvc.perform(get("/api/v1/bot/status").session(agent))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.configured").value(true));
    }

    @Test
    void signedOutGetsNoAnswer() throws Exception {
        mockMvc.perform(get("/api/v1/bot/status")).andExpect(status().isUnauthorized());
    }
}
