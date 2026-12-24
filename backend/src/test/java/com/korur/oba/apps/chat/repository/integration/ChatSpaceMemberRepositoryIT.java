package com.korur.oba.apps.chat.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.repository.ChatSpaceMemberRepository;
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Runs the space reader queries against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * The organization group rule the queries repeat (Everyone without agents,
 * live custom group members, live groups of the space's organization only)
 * cannot be checked on a mock. Starting the context also proves that the space
 * entities and the space columns of chat channels pass Hibernate's schema
 * validation. Each test creates its own organizations and users and removes
 * them in the cleanup, so a database shared with a running backend is not
 * disturbed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
class ChatSpaceMemberRepositoryIT extends ObaIntegrationTest {

    @Autowired
    private ChatSpaceMemberRepository chatSpaceMemberRepository;

    @Autowired
    private ChatSpaceOrganizationGroupRepository chatSpaceOrganizationGroupRepository;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<UUID> organizationIds = new ArrayList<>();
    private final List<UUID> userIds = new ArrayList<>();
    private UUID organizationId;
    private UUID spaceId;

    @BeforeEach
    void setUp() {
        organizationId = insertOrganization();
        spaceId = insertSpace(organizationId, 0, false);
    }

    @AfterEach
    void cleanUp() {
        // Memberships hold the organization without a cascade, so they go first.
        for (UUID id : organizationIds) {
            jdbc.update("DELETE FROM shrine.organization_members WHERE organization_id = ?", id);
            jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", id);
        }
        for (UUID id : userIds) {
            jdbc.update("DELETE FROM shrine.users WHERE id = ?", id);
        }
    }

    @Nested
    @DisplayName("existsReader: whether a user reads a space")
    class ExistsReader {

        @Test
        @DisplayName("A user named on the space reads it")
        void namedMember_isReader() {
            // Arrange
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            insertSpaceMember(spaceId, ada);

            // Act
            boolean reader = chatSpaceMemberRepository.existsReader(spaceId, ada);

            // Assert
            assertThat(reader).isTrue();
        }

        @Test
        @DisplayName("Every person reads a space with the Everyone group, an agent does not")
        void everyoneGroup_reachesPeopleButNotAgents() {
            // Arrange
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID agent = insertMember(insertAgent(), "ACTIVE");
            insertSpaceGroupLink(spaceId, insertGroup(organizationId, "EVERYONE", false));

            // Act
            boolean personReads = chatSpaceMemberRepository.existsReader(spaceId, ada);
            boolean agentReads = chatSpaceMemberRepository.existsReader(spaceId, agent);

            // Assert
            assertThat(personReads).isTrue();
            assertThat(agentReads).isFalse();
        }

        @Test
        @DisplayName("A custom group reaches only its live members")
        void customGroup_reachesOnlyLiveMembers() {
            // Arrange
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID alan = insertMember(insertUser("alan"), "ACTIVE");
            UUID grace = insertMember(insertUser("grace"), "ACTIVE");
            UUID groupId = insertGroup(organizationId, "CUSTOM", false);
            insertGroupMember(groupId, ada, false);
            insertGroupMember(groupId, alan, true);
            insertSpaceGroupLink(spaceId, groupId);

            // Act
            boolean adaReads = chatSpaceMemberRepository.existsReader(spaceId, ada);
            boolean alanReads = chatSpaceMemberRepository.existsReader(spaceId, alan);
            boolean graceReads = chatSpaceMemberRepository.existsReader(spaceId, grace);

            // Assert
            assertThat(adaReads).isTrue();
            assertThat(alanReads).isFalse();
            assertThat(graceReads).isFalse();
        }

        @Test
        @DisplayName("A deleted group or a group of another organization reaches nobody")
        void deletedOrForeignGroup_reachesNobody() {
            // Arrange
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID deletedGroup = insertGroup(organizationId, "CUSTOM", true);
            insertGroupMember(deletedGroup, ada, false);
            insertSpaceGroupLink(spaceId, deletedGroup);
            UUID foreignGroup = insertGroup(insertOrganization(), "EVERYONE", false);
            insertSpaceGroupLink(spaceId, foreignGroup);

            // Act
            boolean reader = chatSpaceMemberRepository.existsReader(spaceId, ada);

            // Assert
            assertThat(reader).isFalse();
        }

        @Test
        @DisplayName("A disabled membership or a deleted space has no readers")
        void disabledMemberOrDeletedSpace_isNoReader() {
            // Arrange
            UUID alan = insertMember(insertUser("alan"), "DISABLED");
            insertSpaceMember(spaceId, alan);
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID deletedSpace = insertSpace(organizationId, 1, true);
            insertSpaceMember(deletedSpace, ada);

            // Act
            boolean disabledReads = chatSpaceMemberRepository.existsReader(spaceId, alan);
            boolean deletedSpaceReads = chatSpaceMemberRepository.existsReader(deletedSpace, ada);

            // Assert
            assertThat(disabledReads).isFalse();
            assertThat(deletedSpaceReads).isFalse();
        }
    }

    @Nested
    @DisplayName("findReaderIds: the readers of a space")
    class FindReaderIds {

        @Test
        @DisplayName("Named members and group members are listed once each")
        void namedAndGroupMembers_areListedOnce() {
            // Arrange
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID grace = insertMember(insertUser("grace"), "ACTIVE");
            UUID outsider = insertMember(insertUser("alan"), "ACTIVE");
            UUID groupId = insertGroup(organizationId, "CUSTOM", false);
            insertGroupMember(groupId, ada, false);
            insertGroupMember(groupId, grace, false);
            insertSpaceGroupLink(spaceId, groupId);
            insertSpaceMember(spaceId, ada);

            // Act
            List<UUID> readers = chatSpaceMemberRepository.findReaderIds(spaceId);

            // Assert
            assertThat(readers).containsExactlyInAnyOrder(ada, grace);
            assertThat(readers).doesNotContain(outsider);
        }
    }

    @Nested
    @DisplayName("findSpaceIdsByReader: the spaces a user reads")
    class FindSpaceIdsByReader {

        @Test
        @DisplayName("The user's live spaces come in the organization's order")
        void liveSpaces_inOrder() {
            // Arrange
            UUID ada = insertMember(insertUser("ada"), "ACTIVE");
            UUID first = insertSpace(organizationId, -1, false);
            UUID deleted = insertSpace(organizationId, 2, true);
            UUID notRead = insertSpace(organizationId, 3, false);
            insertSpaceMember(spaceId, ada);
            insertSpaceMember(deleted, ada);
            insertSpaceGroupLink(first, insertGroup(organizationId, "EVERYONE", false));

            // Act
            List<UUID> spaces = chatSpaceMemberRepository.findSpaceIdsByReader(organizationId, ada);

            // Assert
            assertThat(spaces).containsExactly(first, spaceId);
            assertThat(spaces).doesNotContain(deleted, notRead);
        }
    }

    @Nested
    @DisplayName("findSpaceIdsByOrganizationIdAndGroupId: the spaces a group is assigned to")
    class FindSpaceIdsByOrganizationIdAndGroupId {

        @Test
        @DisplayName("Only the live spaces of a live group are found")
        void liveGroup_findsItsLiveSpaces() {
            // Arrange
            UUID groupId = insertGroup(organizationId, "CUSTOM", false);
            UUID deletedSpace = insertSpace(organizationId, 1, true);
            insertSpaceGroupLink(spaceId, groupId);
            insertSpaceGroupLink(deletedSpace, groupId);
            UUID deletedGroup = insertGroup(organizationId, "CUSTOM", true);
            insertSpaceGroupLink(spaceId, deletedGroup);

            // Act
            List<UUID> liveGroupSpaces = chatSpaceOrganizationGroupRepository
                    .findSpaceIdsByOrganizationIdAndGroupId(organizationId, groupId);
            List<UUID> deletedGroupSpaces = chatSpaceOrganizationGroupRepository
                    .findSpaceIdsByOrganizationIdAndGroupId(organizationId, deletedGroup);

            // Assert
            assertThat(liveGroupSpaces).containsExactly(spaceId);
            assertThat(deletedGroupSpaces).isEmpty();
        }
    }

    private UUID insertOrganization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                id, "itest " + id);
        organizationIds.add(id);
        return id;
    }

    private UUID insertUser(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.users (id, email, first_name, last_name, status)
                VALUES (?, ?, ?, 'itest', 'ACTIVE'::shrine_identity_user_status_enum)
                """, id, name + "-" + id + "@itest.example", name);
        userIds.add(id);
        return id;
    }

    private UUID insertAgent() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.users (id, email, first_name, status, kind, agent_role, agent_flow, agent_provider,
                                          agent_organization_id)
                VALUES (?, ?, ?, 'ACTIVE'::shrine_identity_user_status_enum, 'AGENT'::shrine_identity_user_kind_enum,
                        'CYBERSECURITY_ENGINEER'::shrine_identity_agent_role_enum,
                        'ROUTINE'::shrine_identity_agent_flow_enum,
                        'ANTHROPIC'::shrine_identity_agent_provider_enum, ?)
                """, id, id + "@example.test", "agent " + id, organizationId);
        userIds.add(id);
        return id;
    }

    private UUID insertMember(UUID userId, String status) {
        jdbc.update("""
                INSERT INTO shrine.organization_members (id, organization_id, user_id, status, deleted)
                VALUES (?, ?, ?, CAST(? AS shrine_organization_member_status_enum), false)
                """, UUID.randomUUID(), organizationId, userId, status);
        return userId;
    }

    private UUID insertSpace(UUID organization, int position, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.chat_spaces (id, name, position, organization_id, deleted)
                VALUES (?, ?, ?, ?, ?)
                """, id, "space " + id, position, organization, deleted);
        return id;
    }

    private void insertSpaceMember(UUID space, UUID userId) {
        jdbc.update("INSERT INTO kazan.chat_space_members (id, space_id, user_id) VALUES (?, ?, ?)",
                UUID.randomUUID(), space, userId);
    }

    private UUID insertGroup(UUID organization, String type, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.organization_groups (id, organization_id, name, type, deleted)
                VALUES (?, ?, ?, CAST(? AS shrine_organization_group_type_enum), ?)
                """, id, organization, "group " + id, type, deleted);
        return id;
    }

    private void insertGroupMember(UUID groupId, UUID userId, boolean deleted) {
        jdbc.update("""
                INSERT INTO shrine.organization_group_members (id, group_id, user_id, deleted)
                VALUES (?, ?, ?, ?)
                """, UUID.randomUUID(), groupId, userId, deleted);
    }

    private void insertSpaceGroupLink(UUID space, UUID groupId) {
        jdbc.update("INSERT INTO kazan.chat_space_organization_groups (id, space_id, group_id) VALUES (?, ?, ?)",
                UUID.randomUUID(), space, groupId);
    }
}
