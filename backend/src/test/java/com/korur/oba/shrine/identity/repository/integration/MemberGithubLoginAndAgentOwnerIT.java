package com.korur.oba.shrine.identity.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Runs the unique index of the GitHub login of an organization member, the check of the agent owner of
 * shrine.users, and the unique keys of the pull request approval tables, against the Flyway-migrated
 * PostgreSQL schema.
 *
 * A login is unique inside one organization whatever its case, may repeat across organizations, and is
 * released when the membership is removed. An owner belongs only on an agent. Each test creates its own
 * rows with random ids and removes them in the cleanup, so a database shared with a running backend is
 * not disturbed.
 */
class MemberGithubLoginAndAgentOwnerIT extends ObaIntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    private final List<UUID> organizationIds = new ArrayList<>();
    private final List<UUID> userIds = new ArrayList<>();

    @AfterEach
    void cleanUp() {
        for (UUID id : organizationIds) {
            jdbc.update("DELETE FROM kazan.pull_request_approvals WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM kazan.pull_request_pushers WHERE organization_id = ?", id);
        }
        for (UUID id : userIds) {
            jdbc.update("DELETE FROM shrine.organization_members WHERE user_id = ?", id);
            jdbc.update("DELETE FROM shrine.users WHERE id = ?", id);
        }
        for (UUID id : organizationIds) {
            jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", id);
        }
    }

    private UUID organization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, 'itest organization', 'ACTIVE'::shrine_organization_status_enum)", id);
        organizationIds.add(id);
        return id;
    }

    private UUID human() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.users (id, email) VALUES (?, ?)", id, id + "@example.test");
        userIds.add(id);
        return id;
    }

    private UUID member(UUID organization, String githubLogin) {
        UUID user = human();
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organization_members (id, organization_id, user_id, github_login) VALUES (?, ?, ?, ?)",
                id, organization, user, githubLogin);
        return id;
    }

    private UUID agent(UUID organization, UUID ownerUserId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.users (id, email, first_name, kind, agent_role, agent_flow, agent_provider,
                                          agent_organization_id, agent_owner_user_id)
                VALUES (?, ?, ?, 'AGENT'::shrine_identity_user_kind_enum,
                        'CYBERSECURITY_ENGINEER'::shrine_identity_agent_role_enum,
                        'ROUTINE'::shrine_identity_agent_flow_enum,
                        'ANTHROPIC'::shrine_identity_agent_provider_enum, ?, ?)
                """, id, id + "@example.test", "agent " + id, organization, ownerUserId);
        userIds.add(id);
        return id;
    }

    private String randomLogin() {
        return "Login-" + UUID.randomUUID().toString().substring(0, 8);
    }

    @Test
    void insert_githubLoginOnMember_isStored() {
        UUID organization = organization();
        String login = randomLogin();
        UUID member = member(organization, login);

        assertEquals(login, jdbc.queryForObject("SELECT github_login FROM shrine.organization_members WHERE id = ?", String.class, member));
    }

    @Test
    void insert_sameGithubLoginInTwoOrganizations_isAllowed() {
        String login = randomLogin();
        UUID first = organization();
        UUID second = organization();
        member(first, login);

        assertDoesNotThrow(() -> member(second, login));
    }

    @Test
    void insert_sameGithubLoginIgnoringCaseInOneOrganization_isRefused() {
        UUID organization = organization();
        String login = randomLogin();
        member(organization, login);

        assertThrows(DataIntegrityViolationException.class, () -> member(organization, login.toUpperCase()));
    }

    @Test
    void insert_githubLoginAfterMembershipRemoved_isAllowed() {
        UUID organization = organization();
        String login = randomLogin();
        UUID removed = member(organization, login);
        jdbc.update("UPDATE shrine.organization_members SET deleted = TRUE WHERE id = ?", removed);

        assertDoesNotThrow(() -> member(organization, login));
    }

    @Test
    void insert_severalMembersWithoutGithubLogin_areAllowed() {
        UUID organization = organization();

        assertDoesNotThrow(() -> {
            member(organization, null);
            member(organization, null);
        });
    }

    @Test
    void insert_agentOwnerOnAgent_isStored() {
        UUID owner = human();
        UUID agent = agent(organization(), owner);

        assertEquals(owner, jdbc.queryForObject("SELECT agent_owner_user_id FROM shrine.users WHERE id = ?", UUID.class, agent));
    }

    @Test
    void update_agentOwnerOnHuman_isRefused() {
        UUID owner = human();
        UUID person = human();

        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE shrine.users SET agent_owner_user_id = ? WHERE id = ?", owner, person));
    }

    @Test
    void deleteOwner_clearsAgentOwner() {
        UUID owner = human();
        UUID agent = agent(organization(), owner);

        jdbc.update("DELETE FROM shrine.users WHERE id = ?", owner);

        assertEquals(null, jdbc.queryForObject("SELECT agent_owner_user_id FROM shrine.users WHERE id = ?", UUID.class, agent));
    }

    @Test
    void insert_secondApprovalOfSameHeadCommit_isRefused() {
        UUID organization = organization();
        UUID approver = human();
        String sha = "a".repeat(40);
        approval(organization, approver, sha);

        assertThrows(DataIntegrityViolationException.class, () -> approval(organization, approver, sha));
        assertDoesNotThrow(() -> approval(organization, approver, "b".repeat(40)));
    }

    @Test
    void insert_pusherDeliveryRedelivered_isRefused() {
        UUID organization = organization();
        String delivery = UUID.randomUUID().toString();
        pusher(organization, delivery);

        assertThrows(DataIntegrityViolationException.class, () -> pusher(organization, delivery));
    }

    private void approval(UUID organization, UUID approver, String headSha) {
        jdbc.update("""
                INSERT INTO kazan.pull_request_approvals
                    (repository_full_name, pr_number, head_sha, approved_at, organization_id, approved_by_user_id)
                VALUES ('korurlabs/itest', 1, ?, CURRENT_TIMESTAMP, ?, ?)
                """, headSha, organization, approver);
    }

    private void pusher(UUID organization, String delivery) {
        jdbc.update("""
                INSERT INTO kazan.pull_request_pushers
                    (repository_full_name, pr_number, sender_login, head_sha, github_delivery_id, action, received_at, organization_id)
                VALUES ('korurlabs/itest', 1, 'someone', ?, ?, 'OPENED'::kazan_pull_request_pusher_action_enum, CURRENT_TIMESTAMP, ?)
                """, "c".repeat(40), delivery, organization);
    }
}
