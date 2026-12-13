package com.supportplatform.user;

import com.supportplatform.AbstractIntegrationTest;
import com.supportplatform.auth.dto.AcceptInviteRequest;
import com.supportplatform.auth.dto.LoginRequest;
import com.supportplatform.user.dto.ChangeRoleRequest;
import com.supportplatform.user.dto.InviteUserRequest;
import com.supportplatform.conversation.dto.AssignConversationRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;

import java.util.UUID;

import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class UserManagementTest extends AbstractIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void ownerCanInviteAndTheInviteeCanActivateAndLogIn() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Invite Co", "Invite Owner", "invite-owner-1@example.com", "password123");

        MvcResult inviteResult = mockMvc.perform(post("/api/v1/users/invite")
                        .session(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteUserRequest("new-agent@example.com", "New Agent", UserRole.AGENT))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("AGENT"))
                .andExpect(jsonPath("$.inviteToken").isNotEmpty())
                .andReturn();

        String token = objectMapper.readTree(inviteResult.getResponse().getContentAsString()).get("inviteToken").asText();

        mockMvc.perform(post("/api/v1/auth/accept-invite")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AcceptInviteRequest(token, "agent-password123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("new-agent@example.com"));

        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new LoginRequest("new-agent@example.com", "agent-password123"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("AGENT"));
    }

    @Test
    void acceptingWithAnInvalidTokenIsRejected() throws Exception {
        mockMvc.perform(post("/api/v1/auth/accept-invite")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AcceptInviteRequest("not-a-real-token", "password123"))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adminCannotInviteAnOwnerOrAdmin() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Boundary Co", "Boundary Owner", "boundary-owner-1@example.com", "password123");
        MockHttpSession admin = inviteActivateAndLogin(owner, "boundary-admin-1@example.com", "Boundary Admin", UserRole.ADMIN, "admin-password123");

        mockMvc.perform(post("/api/v1/users/invite")
                        .session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteUserRequest("wannabe-admin@example.com", "Wannabe", UserRole.ADMIN))))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/users/invite")
                        .session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteUserRequest("wannabe-owner@example.com", "Wannabe", UserRole.OWNER))))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanInviteManagersAndAgents() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Boundary Co 2", "Boundary Owner 2", "boundary-owner-2@example.com", "password123");
        MockHttpSession admin = inviteActivateAndLogin(owner, "boundary-admin-2@example.com", "Boundary Admin 2", UserRole.ADMIN, "admin-password123");

        mockMvc.perform(post("/api/v1/users/invite")
                        .session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteUserRequest("new-manager@example.com", "New Manager", UserRole.MANAGER))))
                .andExpect(status().isCreated());
    }

    @Test
    void adminCannotDisableOrChangeRoleOfTheOwner() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Boundary Co 3", "Boundary Owner 3", "boundary-owner-3@example.com", "password123");
        MockHttpSession admin = inviteActivateAndLogin(owner, "boundary-admin-3@example.com", "Boundary Admin 3", UserRole.ADMIN, "admin-password123");

        String ownerId = extractUserId(owner);

        mockMvc.perform(post("/api/v1/users/" + ownerId + "/disable").session(admin))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/users/" + ownerId + "/role")
                        .session(admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChangeRoleRequest(UserRole.AGENT))))
                .andExpect(status().isForbidden());
    }

    @Test
    void theLastOwnerCannotBeDisabledOrDemoted() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Last Owner Co", "Last Owner", "last-owner-1@example.com", "password123");
        String ownerId = extractUserId(owner);

        mockMvc.perform(post("/api/v1/users/" + ownerId + "/disable").session(owner))
                .andExpect(status().isConflict());

        mockMvc.perform(patch("/api/v1/users/" + ownerId + "/role")
                        .session(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ChangeRoleRequest(UserRole.ADMIN))))
                .andExpect(status().isConflict());
    }

    @Test
    void aSecondOwnerCanBeDemotedOrDisabled() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Second Owner Co", "First Owner", "second-owner-1@example.com", "password123");
        MockHttpSession secondOwner = inviteActivateAndLogin(owner, "second-owner-2@example.com", "Second Owner", UserRole.OWNER, "owner2-password123");
        String secondOwnerId = extractUserId(secondOwner);

        mockMvc.perform(post("/api/v1/users/" + secondOwnerId + "/disable").session(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISABLED"));
    }

    @Test
    void aRemovedMemberIsSignedOutAndTheirEmailCanJoinAnotherWorkspace() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Remove Co", "Remove Owner", "remove-owner-1@example.com", "password123");
        MockHttpSession agent = inviteActivateAndLogin(owner, "remove-agent-1@example.com", "Remove Agent", UserRole.AGENT, "agent-password123");
        String agentId = extractUserId(agent);
        String conversationId = startConversation(owner, createCustomer(owner, "+2348030000991", "Remove Customer"));
        mockMvc.perform(post("/api/v1/conversations/" + conversationId + "/assign").session(owner)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AssignConversationRequest(UUID.fromString(agentId)))))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/users/" + agentId + "/remove").session(owner)).andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/users/me").session(agent)).andExpect(status().isUnauthorized());
        login("remove-agent-1@example.com", "agent-password123").andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/users").session(owner)).andExpect(jsonPath("$[*].id", not(hasItem(agentId))));
        mockMvc.perform(get("/api/v1/conversations/" + conversationId).session(owner))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.assignedAgentId").isEmpty());
        mockMvc.perform(get("/api/v1/audit-log").session(owner))
                .andExpect(jsonPath("$.content[0].action").value("USER_REMOVED"))
                .andExpect(jsonPath("$.content[0].detail").value("Removed remove-agent-1@example.com"));

        // Gone for good: no way back through the old id.
        mockMvc.perform(post("/api/v1/users/" + agentId + "/enable").session(owner)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/users/" + agentId + "/resend-invite").session(owner)).andExpect(status().isNotFound());

        MockHttpSession otherOwner = registerTenantAndGetSession("Remove Co 2", "Other Owner", "remove-owner-2@example.com", "password123");
        inviteActivateAndLogin(otherOwner, "remove-agent-1@example.com", "Remove Agent", UserRole.ADMIN, "new-password123");
    }

    @Test
    void removalFollowsTheSameLimitsAsDisabling() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Remove Limits Co", "Limits Owner", "remove-limits-1@example.com", "password123");
        MockHttpSession admin = inviteActivateAndLogin(owner, "remove-limits-2@example.com", "Limits Admin", UserRole.ADMIN, "admin-password123");
        MockHttpSession stranger = registerTenantAndGetSession("Remove Limits Co 2", "Stranger", "remove-limits-3@example.com", "password123");
        String ownerId = extractUserId(owner);
        String adminId = extractUserId(admin);

        mockMvc.perform(post("/api/v1/users/" + ownerId + "/remove").session(admin)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/users/" + ownerId + "/remove").session(owner)).andExpect(status().isConflict());
        mockMvc.perform(post("/api/v1/users/" + adminId + "/remove").session(stranger)).andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/users/" + adminId + "/resend-invite").session(stranger)).andExpect(status().isNotFound());
    }

    @Test
    void resendingReplacesAnExpiredInvite() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Resend Co", "Resend Owner", "resend-owner-1@example.com", "password123");
        JsonNode invite = invite(owner, "resend-agent-1@example.com");
        String id = invite.get("id").asText();
        String oldToken = invite.get("inviteToken").asText();
        jdbc.update("UPDATE app_user SET invite_token_expires_at = now() - interval '1 day' WHERE id = ?::uuid", id);
        accept(oldToken).andExpect(status().isBadRequest());

        String newToken = objectMapper.readTree(mockMvc.perform(post("/api/v1/users/" + id + "/resend-invite").session(owner))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).get("inviteToken").asText();

        accept(oldToken).andExpect(status().isBadRequest());
        accept(newToken).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/users/" + id + "/resend-invite").session(owner)).andExpect(status().isConflict());
    }

    @Test
    void enablingSomeoneWhoNeverJoinedInvitesThemAgain() throws Exception {
        MockHttpSession owner = registerTenantAndGetSession("Reinvite Co", "Reinvite Owner", "reinvite-owner-1@example.com", "password123");
        String id = invite(owner, "reinvite-agent-1@example.com").get("id").asText();
        mockMvc.perform(post("/api/v1/users/" + id + "/disable").session(owner)).andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/users/" + id + "/enable").session(owner))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.inviteExpiresAt").isNotEmpty());
    }

    private JsonNode invite(MockHttpSession session, String email) throws Exception {
        return objectMapper.readTree(mockMvc.perform(post("/api/v1/users/invite").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new InviteUserRequest(email, "Invited Agent", UserRole.AGENT))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString());
    }

    private ResultActions accept(String token) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/accept-invite").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new AcceptInviteRequest(token, "agent-password123"))));
    }

    private ResultActions login(String email, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new LoginRequest(email, password))));
    }
}
