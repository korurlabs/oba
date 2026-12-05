package com.korur.oba.shrine.organization.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.support.AbstractAgentIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.AgentFlow;
import com.korur.oba.shrine.identity.enums.AgentProvider;
import com.korur.oba.shrine.invitation.entity.Invitation;
import com.korur.oba.shrine.invitation.enums.InvitationStatus;
import com.korur.oba.shrine.invitation.repository.InvitationRepository;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Setting a person's GitHub login against the real schema. The login belongs to one membership: only a
 * person with ADMIN or OWNER of that organization sets it, an agent never does whatever role its membership
 * holds, no agent holds one, and within one organization one login belongs to one live membership ignoring
 * case. Another organization, even one the same person owns, never changes it.
 */
class OrganizationMemberGithubLoginIT extends AbstractAgentIT {

    @Autowired
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Autowired
    private InvitationRepository invitationRepository;

    private static MockHttpServletRequestBuilder loginPath(Tenant tenant, Object userId) {
        return patch("/organizations/" + tenant.id() + "/members/" + userId + "/github-login");
    }

    private static String body(String githubLogin) {
        return githubLogin == null ? "{\"githubLogin\":null}" : "{\"githubLogin\":\"" + githubLogin + "\"}";
    }

    private ResultActions setLogin(Tenant tenant, RequestPostProcessor jwt, Object userId, String githubLogin)
            throws Exception {
        return mockMvc.perform(in(tenant, loginPath(tenant, userId), jwt, body(githubLogin)));
    }

    /** The login of the user's live membership in the tenant's organization. */
    private String storedLogin(Tenant tenant, Object userId) {
        List<String> logins = jdbcTemplate.queryForList("SELECT github_login FROM shrine.organization_members "
                + "WHERE organization_id = ?::uuid AND user_id = ?::uuid AND deleted = FALSE", String.class,
                tenant.id(), userId.toString());
        assertEquals(1, logins.size());
        return logins.getFirst();
    }

    /** The audit entries of the tenant that record the actor clearing the membership's login. */
    private long clearedLoginAudits(Tenant tenant, UUID memberId, UUID actorId, String clearedLogin) {
        return count("SELECT count(*) FROM dojo.audit_logs WHERE organization_id = ?::uuid "
                + "AND action = 'MEMBER_GITHUB_LOGIN_CHANGED' AND entity_id = ?::uuid AND user_id = ?::uuid "
                + "AND old_values ->> 'githubLogin' = ? AND new_values ->> 'githubLogin' IS NULL", tenant.id(),
                memberId.toString(), actorId.toString(), clearedLogin);
    }

    private UUID approverIdOf(Tenant tenant, String githubLogin) {
        return organizationMemberQueryService.findMemberByGithubLogin(tenant.organization().getId(), githubLogin)
                .orElseThrow().getUser().getId();
    }

    @Test
    void updateGithubLogin_byAdmin_storesAndReturnsTheLoginAndAuditsIt() throws Exception {
        Tenant tenant = newTenant();
        User person = tenant.member().getUser();

        setLogin(tenant, jwtOf(tenant.admin().getUser()), person.getId(), "octocat")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").value(person.getId().toString()))
                .andExpect(jsonPath("$.data.githubLogin").value("octocat"));

        assertEquals("octocat", storedLogin(tenant, person.getId()));
        assertEquals(1L, count("SELECT count(*) FROM dojo.audit_logs WHERE organization_id = ?::uuid "
                + "AND action = 'MEMBER_GITHUB_LOGIN_CHANGED' AND new_values ->> 'githubLogin' = ?", tenant.id(),
                "octocat"));
    }

    @Test
    void updateGithubLogin_nullLogin_clearsIt() throws Exception {
        Tenant tenant = newTenant();
        User person = tenant.member().getUser();
        setLogin(tenant, jwtOf(tenant.owner().getUser()), person.getId(), "octocat").andExpect(status().isOk());

        setLogin(tenant, jwtOf(tenant.owner().getUser()), person.getId(), null).andExpect(status().isOk());

        assertNull(storedLogin(tenant, person.getId()));
    }

    @Test
    void updateGithubLogin_byMember_answers403IncorrectRoleAndStoresNothing() throws Exception {
        Tenant tenant = newTenant();
        User person = tenant.admin().getUser();

        setLogin(tenant, jwtOf(tenant.member().getUser()), person.getId(), "octocat")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("GEN_SEC_003"))
                .andExpect(jsonPath("$.error.errorValues.requiredRole").value("ADMIN"));

        assertNull(storedLogin(tenant, person.getId()));
    }

    @Test
    void updateGithubLogin_byAgent_answers403AgentActionRefused() throws Exception {
        Tenant tenant = newTenant();
        String agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN");
        String token = issueToken(tenant, agentId);
        User person = tenant.member().getUser();

        mockMvc.perform(loginPath(tenant, person.getId())
                        .header("Authorization", "Bearer " + token)
                        .header("X-Organization-ID", tenant.id())
                        .contentType("application/json").content(body("octocat")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"))
                .andExpect(jsonPath("$.error.errorValues.action").value("MEMBER_GITHUB_LOGIN"));

        assertNull(storedLogin(tenant, person.getId()));
    }

    @Test
    void updateGithubLogin_byAgentHoldingAdmin_answers403AgentActionRefused() throws Exception {
        Tenant tenant = newTenant();
        String agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.ROUTINE, AgentProvider.ANTHROPIC, "KAZAN");
        String token = issueToken(tenant, agentId);
        jdbcTemplate.update("UPDATE shrine.organization_members SET role = 'ADMIN'::shrine_organization_member_role_enum "
                + "WHERE user_id = ?::uuid", agentId);
        User person = tenant.member().getUser();

        mockMvc.perform(loginPath(tenant, person.getId())
                        .header("Authorization", "Bearer " + token)
                        .header("X-Organization-ID", tenant.id())
                        .contentType("application/json").content(body("octocat")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("AGT_SEC_002"));

        assertNull(storedLogin(tenant, person.getId()));
    }

    @Test
    void updateGithubLogin_ofAnAgent_answers422AgentTargetRefused() throws Exception {
        Tenant tenant = newTenant();
        String agentId = createAgent(tenant, uniqueAgentName(), AgentFlow.API, AgentProvider.OPENAI, "KAZAN");

        setLogin(tenant, jwtOf(tenant.owner().getUser()), agentId, "octocat")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("AGT_VAL_001"));

        assertNull(storedLogin(tenant, agentId));
    }

    @Test
    void updateGithubLogin_loginOfAnotherMemberIgnoringCase_answers409LoginTaken() throws Exception {
        Tenant tenant = newTenant();
        setLogin(tenant, jwtOf(tenant.owner().getUser()), tenant.member().getUser().getId(), "octocat")
                .andExpect(status().isOk());

        setLogin(tenant, jwtOf(tenant.owner().getUser()), tenant.admin().getUser().getId(), "OctoCat")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("ORG_STA_007"))
                .andExpect(jsonPath("$.error.errorValues.githubLogin").value("OctoCat"));

        assertNull(storedLogin(tenant, tenant.admin().getUser().getId()));
    }

    @Test
    void updateGithubLogin_sameMemberChangesTheCaseOfItsLogin_succeeds() throws Exception {
        Tenant tenant = newTenant();
        User person = tenant.member().getUser();
        setLogin(tenant, jwtOf(tenant.owner().getUser()), person.getId(), "octocat").andExpect(status().isOk());

        setLogin(tenant, jwtOf(tenant.owner().getUser()), person.getId(), "OctoCat")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.githubLogin").value("OctoCat"));
    }

    @Test
    void updateGithubLogin_sameLoginInTwoOrganizations_succeedsInBoth() throws Exception {
        Tenant first = newTenant();
        Tenant second = newTenant();

        setLogin(first, jwtOf(first.owner().getUser()), first.member().getUser().getId(), "octocat")
                .andExpect(status().isOk());
        setLogin(second, jwtOf(second.owner().getUser()), second.member().getUser().getId(), "OCTOCAT")
                .andExpect(status().isOk());

        assertEquals("octocat", storedLogin(first, first.member().getUser().getId()));
        assertEquals("OCTOCAT", storedLogin(second, second.member().getUser().getId()));
        assertEquals(first.member().getUser().getId(), approverIdOf(first, "octocat"));
        assertEquals(second.member().getUser().getId(), approverIdOf(second, "octocat"));
    }

    @Test
    void updateGithubLogin_selfSetInAnOrganizationThePersonOwns_leavesTheOtherOrganizationUnchanged()
            throws Exception {
        Tenant first = newTenant();
        User person = first.member().getUser();
        User approver = first.admin().getUser();
        setLogin(first, jwtOf(first.owner().getUser()), person.getId(), "mona").andExpect(status().isOk());
        setLogin(first, jwtOf(first.owner().getUser()), approver.getId(), "octocat").andExpect(status().isOk());
        // The person creates a second organization and owns it, so it sets any login there on itself.
        Tenant own = newTenant();
        createMember(own.organization(), person, OrganizationMemberRole.OWNER, OrganizationMemberStatus.ACTIVE);

        setLogin(own, jwtOf(person), person.getId(), "octocat").andExpect(status().isOk());

        assertEquals("octocat", storedLogin(own, person.getId()));
        assertEquals("mona", storedLogin(first, person.getId()));
        assertEquals("octocat", storedLogin(first, approver.getId()));
        assertEquals(approver.getId(), approverIdOf(first, "octocat"));
    }

    @Test
    void updateGithubLogin_adminOfOneOrganizationForAMemberOfAnother_isRefusedAndStoresNothing() throws Exception {
        Tenant first = newTenant();
        Tenant other = newTenant();
        User admin = first.admin().getUser();
        User stranger = other.member().getUser();

        // Through its own organization the other organization's member is no member at all.
        setLogin(first, jwtOf(admin), stranger.getId(), "octocat")
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("ORG_NOT_002"));
        // Through the other organization the admin is no member.
        setLogin(other, jwtOf(admin), stranger.getId(), "octocat")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_001"));

        assertNull(storedLogin(other, stranger.getId()));
    }

    @Test
    void updateGithubLogin_loginOfARemovedMember_succeedsAndRestoringTheRemovedMemberClearsItsLogin()
            throws Exception {
        Tenant tenant = newTenant();
        User leaver = tenant.member().getUser();
        User successor = tenant.admin().getUser();
        RequestPostProcessor owner = jwtOf(tenant.owner().getUser());
        setLogin(tenant, owner, leaver.getId(), "octocat").andExpect(status().isOk());
        mockMvc.perform(in(tenant, delete("/organizations/" + tenant.id() + "/members/" + leaver.getId()), owner, null))
                .andExpect(status().is2xxSuccessful());

        setLogin(tenant, owner, successor.getId(), "octocat").andExpect(status().isOk());
        mockMvc.perform(in(tenant, patch("/organizations/" + tenant.id() + "/members/" + leaver.getId() + "/restore"),
                        owner, null))
                .andExpect(status().isOk());

        assertNull(storedLogin(tenant, leaver.getId()));
        assertEquals("octocat", storedLogin(tenant, successor.getId()));
        assertEquals(successor.getId(), approverIdOf(tenant, "octocat"));
        assertEquals(1L, clearedLoginAudits(tenant, tenant.member().getId(), tenant.owner().getUser().getId(),
                "octocat"));
    }

    @Test
    void acceptInvitation_ofARemovedMemberWhoseLoginWasTaken_restoresTheMembershipWithoutTheLogin()
            throws Exception {
        Tenant tenant = newTenant();
        User leaver = tenant.member().getUser();
        User successor = tenant.admin().getUser();
        RequestPostProcessor owner = jwtOf(tenant.owner().getUser());
        // A membership elsewhere keeps the leaver an active user who may decide an invitation.
        createMember(newTenant().organization(), leaver, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE);
        setLogin(tenant, owner, leaver.getId(), "octocat").andExpect(status().isOk());
        mockMvc.perform(in(tenant, delete("/organizations/" + tenant.id() + "/members/" + leaver.getId()), owner, null))
                .andExpect(status().is2xxSuccessful());
        setLogin(tenant, owner, successor.getId(), "octocat").andExpect(status().isOk());
        Invitation invitation = invitationRepository.saveAndFlush(Invitation.builder()
                .organization(tenant.organization())
                .email(leaver.getEmail())
                .role(OrganizationMemberRole.MEMBER)
                .status(InvitationStatus.PENDING)
                .invitedBy(tenant.owner().getUser())
                .expiresAt(Instant.now().plus(7, ChronoUnit.DAYS))
                .build());

        mockMvc.perform(post("/users/me/invitations/decision").with(jwtOf(leaver))
                        .contentType("application/json")
                        .content("{\"invitationId\":\"" + invitation.getId() + "\",\"decision\":\"ACCEPT\"}"))
                .andExpect(status().isOk());

        assertNull(storedLogin(tenant, leaver.getId()));
        assertEquals("octocat", storedLogin(tenant, successor.getId()));
        assertEquals(1L, clearedLoginAudits(tenant, tenant.member().getId(), leaver.getId(), "octocat"));
    }

    @Test
    void updateGithubLogin_notAGithubUsername_answers422() throws Exception {
        Tenant tenant = newTenant();
        User person = tenant.member().getUser();

        for (String login : new String[] {"", "octo cat", "octo.cat", "-octocat", "octocat-", "octo--cat",
                "a".repeat(40), "mona-lisa_acme", "octo_acme"}) {
            setLogin(tenant, jwtOf(tenant.owner().getUser()), person.getId(), login)
                    .andExpect(status().isUnprocessableEntity());
        }

        assertNull(storedLogin(tenant, person.getId()));
    }

    @Test
    void updateGithubLogin_thirtyNineCharacters_succeed() throws Exception {
        Tenant tenant = newTenant();
        RequestPostProcessor owner = jwtOf(tenant.owner().getUser());
        String dashed = "a-".repeat(19) + "a";

        setLogin(tenant, owner, tenant.member().getUser().getId(), "a".repeat(39)).andExpect(status().isOk());
        setLogin(tenant, owner, tenant.admin().getUser().getId(), dashed).andExpect(status().isOk());

        assertEquals("a".repeat(39), storedLogin(tenant, tenant.member().getUser().getId()));
        assertEquals(dashed, storedLogin(tenant, tenant.admin().getUser().getId()));
    }

    @Test
    void listMembers_showsTheLoginOfThisOrganizationOnly() throws Exception {
        Tenant first = newTenant();
        User person = first.member().getUser();
        Tenant own = newTenant();
        createMember(own.organization(), person, OrganizationMemberRole.OWNER, OrganizationMemberStatus.ACTIVE);
        setLogin(first, jwtOf(first.owner().getUser()), person.getId(), "mona").andExpect(status().isOk());
        setLogin(own, jwtOf(person), person.getId(), "octocat").andExpect(status().isOk());

        String body = mockMvc.perform(in(first, get("/organizations/" + first.id() + "/members"), jwtOf(person), null))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        List<String> logins = JsonPath.read(body,
                "$.data[?(@.userId == '" + person.getId() + "')].githubLogin");
        assertEquals(List.of("mona"), logins);
        assertFalse(body.contains("octocat"));
    }
}
