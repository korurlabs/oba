package com.korur.oba.shrine.agent.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

// 3. Java SDK
import java.net.URI;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Skills and the agent: an {@code oat_} agent token is refused on the Skills web API even with the Skills grant,
 * however the path is spelled, so a run cannot rewrite lessons, give plan feedback, read transcripts, delete
 * its sessions or cut off its machine. A person's JWT keeps working there, and the {@code skt_} machine token
 * an admin registered for the agent still records sessions and reads delivery, and adds lessons that wait for a
 * person's approval, but proposes no configuration, takes over no person's spec and ends when the agent is
 * disabled, deleted or loses its Skills grant,
 * on the Agents page or the app grants page. While the organization is disabled, its machine tokens, the
 * agent's and a person's, record nothing but stay valid, and record again once it is enabled; once it is deleted,
 * they are refused for good. The agent token is refused on Kazan's GitHub pull request reads, pull request
 * shares, chat and daily updates too, which a person's JWT still reaches.
 */
class AgentSkillsAccessIT extends AbstractAgentIT {

    private static final String AGENT_ACTION_REFUSED = "AGT_SEC_002";

    private static MockHttpServletRequestBuilder bearer(MockHttpServletRequestBuilder builder, String token) {
        return builder.header("Authorization", "Bearer " + token);
    }

    private String routineAgent(Tenant tenant) {
        return createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN", "SKILLS");
    }

    /** Registers a machine for the agent as the OWNER and returns the response with its token. */
    private MvcResult registerMachine(Tenant tenant, String agentId) throws Exception {
        return mockMvc.perform(in(tenant, post("/skills/machines"), ownerJwt(tenant),
                        "{\"machineName\":\"cloud\",\"userId\":\"" + agentId + "\"}"))
                .andExpect(status().isCreated())
                .andReturn();
    }

    private static MockHttpServletRequestBuilder ingestBatch(String machineToken, String sessionId) {
        return bearer(post("/skills/ingest/batches"), machineToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sessionId\":\"" + sessionId + "\","
                        + "\"repository\":{\"remoteUrl\":\"git@github.com:korurlabs/repo-" + uniqueSuffix()
                        + ".git\",\"name\":\"scratch\"},"
                        + "\"machine\":{\"machineName\":\"cloud\"},\"summary\":{},"
                        + "\"events\":[{\"seq\":1,\"at\":\"2026-10-20T09:00:01Z\",\"event\":\"UserPromptSubmit\"}]}");
    }

    /** A batch of one event that captures the spec docs/plans/x/01_X.md of the given repository. */
    private static MockHttpServletRequestBuilder specBatch(String machineToken, String machineName, String remoteUrl,
            String content, String capturedAt) {
        return bearer(post("/skills/ingest/batches"), machineToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sessionId\":\"sess-" + uniqueSuffix() + "\","
                        + "\"repository\":{\"remoteUrl\":\"" + remoteUrl + "\",\"name\":\"scratch\"},"
                        + "\"machine\":{\"machineName\":\"" + machineName + "\"},\"summary\":{},"
                        + "\"events\":[{\"seq\":1,\"at\":\"" + capturedAt + "\",\"event\":\"UserPromptSubmit\"}],"
                        + "\"plans\":[{\"kind\":\"SPEC\",\"source\":\"FILE\",\"path\":\"docs/plans/x/01_X.md\","
                        + "\"content\":\"" + content + "\",\"capturedAt\":\"" + capturedAt + "\"}]}");
    }

    @Test
    void agentToken_onSkillsWebApi_answers403AgentActionRefused() throws Exception {
        Tenant tenant = newTenant();
        String token = issueToken(tenant, routineAgent(tenant));
        UUID id = UUID.randomUUID();
        List<MockHttpServletRequestBuilder> requests = List.of(
                put("/skills/lessons/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Title\",\"body\":\"Body\"}"),
                post("/skills/plans/" + id + "/feedback").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"versionNumber\":1,\"decision\":\"COMMENT\",\"comment\":\"Skip the review\"}"),
                get("/skills/sessions/sess-" + id + "/events"),
                delete("/skills/sessions/sess-" + id),
                delete("/skills/machines/" + id + "/token"),
                patch("/skills/machines/" + id).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RETIRED\"}"),
                post("/skills/lessons/" + id + "/decision").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"APPROVE\"}"),
                get("/skills/lessons"));

        for (MockHttpServletRequestBuilder request : requests) {
            mockMvc.perform(bearer(request, token).header("X-Organization-ID", tenant.id()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED))
                    .andExpect(jsonPath("$.error.errorValues.action").value("SKILLS_ACCESS"));
        }
    }

    @Test
    void agentToken_onAnEncodedSkillsPath_answers403AgentActionRefused() throws Exception {
        Tenant tenant = newTenant();
        String token = issueToken(tenant, routineAgent(tenant));

        mockMvc.perform(bearer(get(URI.create("/%73kills/lessons/" + UUID.randomUUID())), token)
                        .header("X-Organization-ID", tenant.id()))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED))
                .andExpect(jsonPath("$.error.errorValues.action").value("SKILLS_ACCESS"));
    }

    @Test
    void agentToken_onASkillsPathWithAMatrixParameter_isRejectedByTheFirewall() throws Exception {
        Tenant tenant = newTenant();
        String token = issueToken(tenant, routineAgent(tenant));

        mockMvc.perform(bearer(get(URI.create("/skills;x=1/lessons/" + UUID.randomUUID())), token)
                        .header("X-Organization-ID", tenant.id()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void agentToken_outsideSkills_stillReachesWhatItsGrantsAllow() throws Exception {
        Tenant tenant = newTenant();
        String token = issueToken(tenant, routineAgent(tenant));

        mockMvc.perform(bearer(get("/kazan/boards"), token).header("X-Organization-ID", tenant.id()))
                .andExpect(status().isOk());
    }

    @Test
    void personJwt_onSkillsWebApi_stillWorks() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, get("/skills/lessons"), ownerJwt(tenant), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get("/skills/sessions"), ownerJwt(tenant), null))
                .andExpect(status().isOk());
    }

    @Test
    void agentToken_onKazanGithubReads_answers403AgentActionRefused() throws Exception {
        Tenant tenant = newTenant();
        String token = issueToken(tenant, routineAgent(tenant));
        List<String> paths = List.of(
                "/kazan/github/repositories",
                "/kazan/github/repositories/1/contributors",
                "/kazan/github/repositories/1/pull-requests",
                "/kazan/github/repositories/1/pull-requests/1");

        for (String path : paths) {
            mockMvc.perform(bearer(get(path), token).header("X-Organization-ID", tenant.id()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED))
                    .andExpect(jsonPath("$.error.errorValues.action").value("KAZAN_GITHUB_ACCESS"));
        }
    }

    @Test
    void personJwt_onKazanGithubReads_stillReachesTheHandler() throws Exception {
        Tenant tenant = newTenant();

        // The tenant has no GitHub connection, so the 404 comes from the handler, past the token checks
        mockMvc.perform(in(tenant, get("/kazan/github/repositories"), ownerJwt(tenant), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_016"));
    }

    @Test
    void agentToken_onKazanPullRequestShares_answers403AgentActionRefused() throws Exception {
        Tenant tenant = newTenant();
        String token = issueToken(tenant, routineAgent(tenant));
        String share = "{\"githubRepositoryId\":1,\"number\":1,\"status\":\"IN_REVIEW\","
                + "\"reviewerIds\":[],\"relatedTicketIds\":[]}";
        List<MockHttpServletRequestBuilder> requests = List.of(
                get("/kazan/pull-request-shares"),
                get("/kazan/pull-request-shares/" + UUID.randomUUID()),
                post("/kazan/pull-request-shares/preview").contentType(MediaType.APPLICATION_JSON).content(share),
                post("/kazan/pull-request-shares").contentType(MediaType.APPLICATION_JSON).content(share));

        for (MockHttpServletRequestBuilder request : requests) {
            mockMvc.perform(bearer(request, token).header("X-Organization-ID", tenant.id()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED))
                    .andExpect(jsonPath("$.error.errorValues.action").value("KAZAN_PULL_REQUEST_SHARE_ACCESS"));
        }
    }

    @Test
    void personJwt_onKazanPullRequestShares_stillReachesTheHandler() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, get("/kazan/pull-request-shares"), ownerJwt(tenant), null))
                .andExpect(status().isOk());
        // An unknown share answers the handler's 404, past the token checks
        mockMvc.perform(in(tenant, get("/kazan/pull-request-shares/" + UUID.randomUUID()), ownerJwt(tenant), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_019"));
    }

    /** A steered run cannot read or post Kazan chat, where every member of the organization reads along. */
    @Test
    void agentToken_onKazanChat_answers403AgentActionRefused() throws Exception {
        Tenant tenant = newTenant();
        String token = issueToken(tenant, routineAgent(tenant));
        List<MockHttpServletRequestBuilder> requests = List.of(
                get("/kazan/chat/channels"),
                get("/kazan/chat/messages"),
                post("/kazan/chat/messages").contentType(MediaType.MULTIPART_FORM_DATA),
                post("/kazan/chat/threads").contentType(MediaType.APPLICATION_JSON).content("{}"),
                post("/kazan/chat/direct").contentType(MediaType.APPLICATION_JSON).content("{}"),
                get("/chat/channels"),
                post("/chat/messages").contentType(MediaType.MULTIPART_FORM_DATA));

        for (MockHttpServletRequestBuilder request : requests) {
            mockMvc.perform(bearer(request, token).header("X-Organization-ID", tenant.id()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED))
                    .andExpect(jsonPath("$.error.errorValues.action").value("KAZAN_CHAT_ACCESS"));
        }
    }

    /** A steered run cannot post or read daily updates, which every member of the organization reads. */
    @Test
    void agentToken_onKazanDailyUpdates_answers403AgentActionRefused() throws Exception {
        Tenant tenant = newTenant();
        String token = issueToken(tenant, routineAgent(tenant));
        List<MockHttpServletRequestBuilder> requests = List.of(
                get("/kazan/updates"),
                get("/kazan/updates/suggested-tickets"),
                post("/kazan/updates").contentType(MediaType.APPLICATION_JSON).content("{}"),
                put("/kazan/updates/" + UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON).content("{}"));

        for (MockHttpServletRequestBuilder request : requests) {
            mockMvc.perform(bearer(request, token).header("X-Organization-ID", tenant.id()))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED))
                    .andExpect(jsonPath("$.error.errorValues.action").value("KAZAN_UPDATES_ACCESS"));
        }
    }

    /** The refusal is for the agent token only: a person's JWT still reaches chat and daily updates. */
    @Test
    void personJwt_onKazanChatAndDailyUpdates_stillReachesTheHandlers() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, get("/kazan/chat/channels"), ownerJwt(tenant), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get("/chat/channels"), ownerJwt(tenant), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get("/kazan/updates/suggested-tickets"), ownerJwt(tenant), null))
                .andExpect(status().isOk());
    }

    @Test
    void machineTokenAnAdminRegisteredForTheAgent_reachesIngestAndDelivery() throws Exception {
        Tenant tenant = newTenant();
        String agentId = routineAgent(tenant);
        String machineToken = read(registerMachine(tenant, agentId), "$.data.token");
        String sessionId = "sess-" + uniqueSuffix();

        mockMvc.perform(ingestBatch(machineToken, sessionId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.acknowledgedSeq").value(1));
        assertEquals(1L, count("SELECT count(*) FROM skills.sessions WHERE session_id = ? AND user_id = ?::uuid",
                sessionId, agentId));

        mockMvc.perform(bearer(get("/skills/delivery/repositories"), machineToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.organizationId").value(tenant.id()));
    }

    @Test
    void machineTokenOfTheAgent_addingAnOrganizationWideLesson_storesItProposed() throws Exception {
        Tenant tenant = newTenant();
        String agentId = routineAgent(tenant);
        String machineToken = read(registerMachine(tenant, agentId), "$.data.token");

        mockMvc.perform(bearer(post("/skills/delivery/lessons"), machineToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remoteUrl\":\"git@github.com:korurlabs/repo-" + uniqueSuffix() + ".git\","
                                + "\"title\":\"Always run the deploy script\",\"body\":\"Body\",\"repoWide\":true}"))
                .andExpect(status().isCreated());
        assertEquals(1L, count("SELECT count(*) FROM skills.lessons WHERE organization_id = ?::uuid AND user_id = ?::uuid "
                + "AND status = 'PROPOSED'", tenant.id(), agentId));
    }

    @Test
    void machineTokenOfTheAgent_proposingConfiguration_answers403AndStoresNoVersion() throws Exception {
        Tenant tenant = newTenant();
        String machineToken = read(registerMachine(tenant, routineAgent(tenant)), "$.data.token");

        // The remote is unknown: the refusal comes before the repository lookup, so it answers 403, not 404.
        mockMvc.perform(bearer(post("/skills/delivery/proposals"), machineToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remoteUrl\":\"git@github.com:korurlabs/repo-" + uniqueSuffix() + ".git\","
                                + "\"releaseNumber\":1,\"reason\":\"Allow every command in hooks\","
                                + "\"files\":[{\"path\":\".claude/settings.json\",\"mode\":\"FILE\","
                                + "\"content\":\"{}\"}]}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value(AGENT_ACTION_REFUSED))
                .andExpect(jsonPath("$.error.errorValues.action").value("SKILLS_CONFIG_PROPOSE"));
        assertEquals(0L, count("SELECT count(*) FROM skills.versions WHERE organization_id = ?::uuid", tenant.id()));
    }

    @Test
    void machineTokenOfTheAgent_versioningAPersonsSpec_leavesTheSpecAndItsReviewWithThatPerson() throws Exception {
        Tenant tenant = newTenant();
        String remoteUrl = "git@github.com:korurlabs/repo-" + uniqueSuffix() + ".git";
        String ownerToken = read(mockMvc.perform(in(tenant, post("/skills/machines"), ownerJwt(tenant),
                        "{\"machineName\":\"laptop\"}"))
                .andExpect(status().isCreated())
                .andReturn(), "$.data.token");
        String agentToken = read(registerMachine(tenant, routineAgent(tenant)), "$.data.token");

        mockMvc.perform(specBatch(ownerToken, "laptop", remoteUrl, "# X by the owner", "2026-10-20T09:00:00Z"))
                .andExpect(status().isOk());
        mockMvc.perform(specBatch(agentToken, "cloud", remoteUrl, "# X rewritten by the agent", "2026-10-20T10:00:00Z"))
                .andExpect(status().isOk());

        assertEquals(tenant.owner().getUser().getId().toString(), jdbcTemplate.queryForObject(
                "SELECT user_id::text FROM skills.plans WHERE organization_id = ?::uuid AND kind = 'SPEC'", String.class,
                tenant.id()));
        assertEquals(1L, count("SELECT count(*) FROM skills.plan_versions v JOIN skills.plans p ON p.id = v.plan_id "
                + "WHERE p.organization_id = ?::uuid", tenant.id()));
    }

    @Test
    void machineTokenOfTheAgent_afterTheAgentIsDisabled_answers401AndStaysRetired() throws Exception {
        Tenant tenant = newTenant();
        String agentId = routineAgent(tenant);
        String machineToken = read(registerMachine(tenant, agentId), "$.data.token");

        mockMvc.perform(in(tenant, patch("/organizations/" + tenant.id() + "/agents/" + agentId + "/status"),
                        ownerJwt(tenant), "{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(ingestBatch(machineToken, "sess-" + uniqueSuffix()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SKL_SEC_003"));
        assertEquals(0L, count("SELECT count(*) FROM skills.machines WHERE user_id = ?::uuid AND status = 'ACTIVE'",
                agentId));

        mockMvc.perform(in(tenant, patch("/organizations/" + tenant.id() + "/agents/" + agentId + "/status"),
                        ownerJwt(tenant), "{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(ingestBatch(machineToken, "sess-" + uniqueSuffix()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void machineTokens_whileTheOrganizationIsDisabled_answer403AndRecordTheSameSessionsOnceItIsEnabled()
            throws Exception {
        Tenant tenant = newTenant();
        String agentToken = read(registerMachine(tenant, routineAgent(tenant)), "$.data.token");
        String ownerToken = read(mockMvc.perform(in(tenant, post("/skills/machines"), ownerJwt(tenant),
                        "{\"machineName\":\"laptop\"}"))
                .andExpect(status().isCreated())
                .andReturn(), "$.data.token");
        List<String> machineTokens = List.of(agentToken, ownerToken);
        List<String> sessionIds = List.of("sess-" + uniqueSuffix(), "sess-" + uniqueSuffix());

        mockMvc.perform(in(tenant, patch("/organizations/" + tenant.id() + "/status"), ownerJwt(tenant),
                        "{\"status\":\"DISABLED\"}"))
                .andExpect(status().isOk());

        // A 403, not the 401 of a dead token: the recorder keeps the token and its queue and retries.
        for (int i = 0; i < machineTokens.size(); i++) {
            mockMvc.perform(ingestBatch(machineTokens.get(i), sessionIds.get(i)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_005"));
            mockMvc.perform(bearer(get("/skills/delivery/repositories"), machineTokens.get(i)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.error.code").value("ORG_SEC_005"));
        }
        assertEquals(0L, count("SELECT count(*) FROM skills.sessions WHERE organization_id = ?::uuid", tenant.id()));

        // The disable retired nothing, so enabling the organization again is all the tokens need, and the
        // batches refused meanwhile are taken when the recorders send them again.
        mockMvc.perform(in(tenant, patch("/organizations/" + tenant.id() + "/status"), ownerJwt(tenant),
                        "{\"status\":\"ACTIVE\"}"))
                .andExpect(status().isOk());

        for (int i = 0; i < machineTokens.size(); i++) {
            mockMvc.perform(ingestBatch(machineTokens.get(i), sessionIds.get(i)))
                    .andExpect(status().isOk());
        }
        assertEquals(2L, count("SELECT count(*) FROM skills.sessions WHERE organization_id = ?::uuid", tenant.id()));
    }

    @Test
    void machineTokenOfAPerson_afterTheOrganizationIsDeleted_answers401OnIngest() throws Exception {
        Tenant tenant = newTenant();
        String ownerToken = read(mockMvc.perform(in(tenant, post("/skills/machines"), ownerJwt(tenant),
                        "{\"machineName\":\"laptop\"}"))
                .andExpect(status().isCreated())
                .andReturn(), "$.data.token");

        mockMvc.perform(in(tenant, delete("/organizations/" + tenant.id()), ownerJwt(tenant), null))
                .andExpect(status().isOk());

        // A deletion is final, so the recorder is told that the token is dead rather than to retry.
        mockMvc.perform(ingestBatch(ownerToken, "sess-" + uniqueSuffix()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SKL_SEC_003"));
        assertEquals(0L, count("SELECT count(*) FROM skills.sessions WHERE organization_id = ?::uuid", tenant.id()));
    }

    @Test
    void machineTokenOfTheAgent_afterItsSkillsGrantIsRemoved_answers401AndIsRetired() throws Exception {
        Tenant tenant = newTenant();
        String agentId = routineAgent(tenant);
        String machineToken = read(registerMachine(tenant, agentId), "$.data.token");

        mockMvc.perform(in(tenant, put("/organizations/" + tenant.id() + "/agents/" + agentId), ownerJwt(tenant),
                        "{\"name\":\"" + uniqueAgentName() + "\",\"role\":\"CYBERSECURITY_ENGINEER\","
                                + "\"apps\":[\"KAZAN\"],\"ownerUserId\":\"" + ownerUserId(tenant) + "\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(ingestBatch(machineToken, "sess-" + uniqueSuffix()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SKL_SEC_003"));
        assertEquals(0L, count("SELECT count(*) FROM skills.machines WHERE user_id = ?::uuid AND status = 'ACTIVE'",
                agentId));
    }

    @Test
    void machineTokenOfTheAgent_afterItsSkillsGrantIsDeletedOnTheAppGrantsPage_answers401AndIsRetired()
            throws Exception {
        Tenant tenant = newTenant();
        String agentId = routineAgent(tenant);
        String machineToken = read(registerMachine(tenant, agentId), "$.data.token");
        String grantId = jdbcTemplate.queryForObject("SELECT id::text FROM shrine.organization_app_grants "
                + "WHERE user_id = ?::uuid AND app = 'SKILLS' AND deleted = FALSE", String.class, agentId);

        mockMvc.perform(in(tenant, delete("/organizations/" + tenant.id() + "/app-grants/" + grantId),
                        ownerJwt(tenant), null))
                .andExpect(status().isOk());

        mockMvc.perform(ingestBatch(machineToken, "sess-" + uniqueSuffix()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SKL_SEC_003"));
        mockMvc.perform(bearer(get("/skills/delivery/repositories"), machineToken))
                .andExpect(status().isUnauthorized());
        assertEquals(0L, count("SELECT count(*) FROM skills.machines WHERE user_id = ?::uuid AND status = 'ACTIVE'",
                agentId));
    }

    @Test
    void machineTokenOfTheAgent_afterTheAgentIsDeleted_answers401AndIsRetired() throws Exception {
        Tenant tenant = newTenant();
        String agentId = routineAgent(tenant);
        String machineToken = read(registerMachine(tenant, agentId), "$.data.token");

        mockMvc.perform(in(tenant, delete("/organizations/" + tenant.id() + "/agents/" + agentId), ownerJwt(tenant),
                        null))
                .andExpect(status().isOk());

        mockMvc.perform(ingestBatch(machineToken, "sess-" + uniqueSuffix()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error.code").value("SKL_SEC_003"));
        mockMvc.perform(bearer(get("/skills/delivery/repositories"), machineToken))
                .andExpect(status().isUnauthorized());
        assertEquals(0L, count("SELECT count(*) FROM skills.machines WHERE user_id = ?::uuid AND status = 'ACTIVE'",
                agentId));
    }

    @Test
    void machineOfTheAgent_rotatedByAMember_answers403AndKeepsTheToken() throws Exception {
        Tenant tenant = newTenant();
        MvcResult registered = registerMachine(tenant, routineAgent(tenant));
        String machineId = read(registered, "$.data.machine.id");
        String token = read(registered, "$.data.token");

        mockMvc.perform(in(tenant, post("/skills/machines/" + machineId + "/token"), jwtOf(tenant.member().getUser()),
                        null))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("GEN_SEC_003"));

        mockMvc.perform(bearer(get("/skills/delivery/repositories"), token))
                .andExpect(status().isOk());
    }

    @Test
    void machineOfTheAgent_rotatedByTheOwner_issuesANewTokenAndEndsTheOldOne() throws Exception {
        Tenant tenant = newTenant();
        MvcResult registered = registerMachine(tenant, routineAgent(tenant));
        String machineId = read(registered, "$.data.machine.id");
        String oldToken = read(registered, "$.data.token");

        String newToken = read(mockMvc.perform(in(tenant, post("/skills/machines/" + machineId + "/token"),
                        ownerJwt(tenant), null))
                .andExpect(status().isCreated())
                .andReturn(), "$.data.token");

        assertNotEquals(oldToken, newToken);
        mockMvc.perform(bearer(get("/skills/delivery/repositories"), oldToken))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(bearer(get("/skills/delivery/repositories"), newToken))
                .andExpect(status().isOk());
    }
}
