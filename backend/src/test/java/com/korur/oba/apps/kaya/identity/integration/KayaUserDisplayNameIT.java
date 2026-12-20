package com.korur.oba.apps.kaya.identity.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.support.ObaIntegrationTest;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Purpose:
 * Proves against the migrated database that a person who left the platform or the organization keeps
 * their name on history, that the organization's agents are named too, and that people of another
 * organization are never named, while the live lookup still leaves deleted people out.
 *
 * Bigger picture:
 * A deleted user and a removed membership are hidden by the soft delete filter of every derived query,
 * so only the native lookup behind {@link KayaUserQueryService#getDisplayNamesIncludingDeleted} reaches
 * those rows, and only that query limits the names to the organization's members and agents. A mock
 * cannot show either, so these tests read real rows.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
class KayaUserDisplayNameIT extends ObaIntegrationTest {

    @Autowired
    private KayaUserQueryService kayaUserQueryService;

    @Nested
    @DisplayName("Naming the people and agents behind history, including people who left")
    class GetDisplayNamesIncludingDeleted {

        @Test
        @DisplayName("A person who left keeps their name on history, and the live lookup leaves them out")
        void deletedPerson_keepsTheNameOnHistory() {
            // Arrange
            // Two members of the organization: one with a name left the platform, one without a profile name
            // is still there; one id names nobody.
            Organization organization = createOrganization();
            User leftPerson = createUser();
            createMember(organization, leftPerson, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE);
            jdbcTemplate.update("UPDATE shrine.users SET first_name = 'Ada', last_name = 'Lovelace' WHERE id = ?",
                    leftPerson.getId());
            jdbcTemplate.update("UPDATE shrine.users SET deleted = TRUE WHERE id = ?", leftPerson.getId());
            User livePerson = createUser();
            createMember(organization, livePerson, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE);
            UUID unknownId = UUID.randomUUID();
            List<UUID> ids = List.of(leftPerson.getId(), livePerson.getId(), unknownId);

            // Act
            Map<UUID, String> historyNames = kayaUserQueryService.getDisplayNamesIncludingDeleted(organization.getId(), ids);
            Map<UUID, String> liveNames = kayaUserQueryService.getDisplayNames(organization.getId(), ids);

            // Assert
            // History names both people, the live one by the sign-in email; the live lookup only the live one.
            assertEquals(Map.of(leftPerson.getId(), "Ada Lovelace", livePerson.getId(), livePerson.getEmail()),
                    historyNames);
            assertEquals(Map.of(livePerson.getId(), livePerson.getEmail()), liveNames);
        }

        @Test
        @DisplayName("A person removed from the organization keeps their name on its history")
        void removedMember_keepsTheNameOnHistory() {
            // Arrange
            // A person with a name was a member of the organization, and the membership was removed since.
            Organization organization = createOrganization();
            User removedPerson = createUser();
            OrganizationMember removedMembership = createMember(organization, removedPerson,
                    OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE);
            jdbcTemplate.update("UPDATE shrine.users SET first_name = 'Grace', last_name = 'Hopper' WHERE id = ?",
                    removedPerson.getId());
            jdbcTemplate.update("UPDATE shrine.organization_members SET deleted = TRUE WHERE id = ?",
                    removedMembership.getId());

            // Act: the organization's history asks for the person's name.
            Map<UUID, String> historyNames = kayaUserQueryService.getDisplayNamesIncludingDeleted(organization.getId(),
                    List.of(removedPerson.getId()));

            // Assert: the removed member is still named.
            assertEquals(Map.of(removedPerson.getId(), "Grace Hopper"), historyNames);
        }

        @Test
        @DisplayName("An agent of the organization is named on its history, without a membership")
        void agentOfTheOrganization_isNamed() {
            // Arrange
            // The organization has an agent, which belongs to it through its own row, not a membership.
            Organization organization = createOrganization();
            UUID agentId = insertAgent(organization, "Scout");

            // Act: the organization's history asks for the agent's name.
            Map<UUID, String> historyNames = kayaUserQueryService.getDisplayNamesIncludingDeleted(organization.getId(),
                    List.of(agentId));

            // Assert: the agent is named by its name.
            assertEquals(Map.of(agentId, "Scout"), historyNames);
        }

        @Test
        @DisplayName("A person who is a member of another organization only is not named")
        void memberOfAnotherOrganizationOnly_isNotNamed() {
            // Arrange
            // A person with a name belongs to another organization and never to this one.
            Organization organization = createOrganization();
            Organization otherOrganization = createOrganization();
            User outsider = createUser();
            createMember(otherOrganization, outsider, OrganizationMemberRole.MEMBER, OrganizationMemberStatus.ACTIVE);
            jdbcTemplate.update("UPDATE shrine.users SET first_name = 'Mallory', last_name = 'Outsider' WHERE id = ?",
                    outsider.getId());

            // Act: this organization's history asks for the person's name.
            Map<UUID, String> historyNames = kayaUserQueryService.getDisplayNamesIncludingDeleted(organization.getId(),
                    List.of(outsider.getId()));

            // Assert: the other organization's person has no name here.
            assertEquals(Map.of(), historyNames);
        }
    }

    /** An agent of the organization, stored as a users row of kind AGENT with its name as first name. */
    private UUID insertAgent(Organization organization, String name) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO shrine.users (id, email, first_name, status, kind, agent_role, agent_flow, agent_provider,
                                          agent_organization_id)
                VALUES (?, ?, ?, 'ACTIVE'::shrine_identity_user_status_enum, 'AGENT'::shrine_identity_user_kind_enum,
                        'CYBERSECURITY_ENGINEER'::shrine_identity_agent_role_enum,
                        'ROUTINE'::shrine_identity_agent_flow_enum,
                        'ANTHROPIC'::shrine_identity_agent_provider_enum, ?)
                """, id, id + "@example.test", name, organization.getId());
        return id;
    }
}
