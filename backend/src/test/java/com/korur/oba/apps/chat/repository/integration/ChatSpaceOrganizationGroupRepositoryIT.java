package com.korur.oba.apps.chat.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party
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
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Runs the query for the spaces an organization group is assigned to against the
 * Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * The query joins the access domain's group table and keeps only live spaces,
 * live groups and groups of the space's own organization, which a mock cannot
 * check. Each test creates its own organizations and removes them in the
 * cleanup, so a database shared with a running backend is not disturbed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
class ChatSpaceOrganizationGroupRepositoryIT extends ObaIntegrationTest {

    @Autowired
    private ChatSpaceOrganizationGroupRepository chatSpaceOrganizationGroupRepository;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<UUID> organizationIds = new ArrayList<>();
    private UUID organizationId;
    private UUID spaceId;

    @BeforeEach
    void setUp() {
        organizationId = insertOrganization();
        spaceId = insertSpace(organizationId, 0, false);
    }

    @AfterEach
    void cleanUp() {
        // Removing an organization removes its spaces, groups and their links with it.
        for (UUID id : organizationIds) {
            jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", id);
        }
    }

    @Nested
    @DisplayName("findSpaceIdsByOrganizationIdAndGroupId: the spaces a group is assigned to")
    class FindSpaceIdsByOrganizationIdAndGroupId {

        @Test
        @DisplayName("A live group finds its live spaces in the organization's order")
        void liveGroup_findsItsSpacesInOrder() {
            // Arrange
            // A live group is assigned to the space at position 0 and to a space before it.
            UUID groupId = insertGroup(organizationId, false);
            UUID first = insertSpace(organizationId, -1, false);
            insertSpaceGroupLink(spaceId, groupId);
            insertSpaceGroupLink(first, groupId);
            // The organization has another space the group is not assigned to.
            insertSpace(organizationId, 1, false);

            // Act: list the spaces of the group.
            List<UUID> spacesOfTheGroup = chatSpaceOrganizationGroupRepository
                    .findSpaceIdsByOrganizationIdAndGroupId(organizationId, groupId);

            // Assert: its two spaces, the one at position -1 first.
            assertThat(spacesOfTheGroup).containsExactly(first, spaceId);
        }

        @Test
        @DisplayName("A deleted space is not found")
        void deletedSpace_isLeftOut() {
            // Arrange: a live group is assigned only to a deleted space.
            UUID groupId = insertGroup(organizationId, false);
            insertSpaceGroupLink(insertSpace(organizationId, 1, true), groupId);

            // Act: list the spaces of the group.
            List<UUID> spacesOfTheGroup = chatSpaceOrganizationGroupRepository
                    .findSpaceIdsByOrganizationIdAndGroupId(organizationId, groupId);

            // Assert: no space is found.
            assertThat(spacesOfTheGroup).isEmpty();
        }

        @Test
        @DisplayName("A deleted group still finds the live spaces it stays assigned to")
        void deletedGroup_findsItsLiveSpaces() {
            // Arrange: a deleted group is still assigned to the space.
            UUID deletedGroup = insertGroup(organizationId, true);
            insertSpaceGroupLink(spaceId, deletedGroup);

            // Act: list the spaces of the group.
            List<UUID> spacesOfTheGroup = chatSpaceOrganizationGroupRepository
                    .findSpaceIdsByOrganizationIdAndGroupId(organizationId, deletedGroup);

            // Assert: the space is found, since the change is applied after the deletion committed.
            assertThat(spacesOfTheGroup).containsExactly(spaceId);
        }

        @Test
        @DisplayName("Asking for the group under another organization finds no spaces")
        void otherOrganization_findsNoSpaces() {
            // Arrange: a live group is assigned to the space, and another organization exists.
            UUID groupId = insertGroup(organizationId, false);
            insertSpaceGroupLink(spaceId, groupId);
            UUID otherOrganization = insertOrganization();

            // Act: list the spaces of the group under the other organization.
            List<UUID> spacesOfTheGroup = chatSpaceOrganizationGroupRepository
                    .findSpaceIdsByOrganizationIdAndGroupId(otherOrganization, groupId);

            // Assert: no space is found.
            assertThat(spacesOfTheGroup).isEmpty();
        }

        @Test
        @DisplayName("A group of another organization linked to a space finds no spaces")
        void foreignGroup_findsNoSpaces() {
            // Arrange: a live group of another organization is linked to this organization's space.
            UUID foreignGroup = insertGroup(insertOrganization(), false);
            insertSpaceGroupLink(spaceId, foreignGroup);

            // Act: list the spaces of that group in this organization.
            List<UUID> spacesOfTheGroup = chatSpaceOrganizationGroupRepository
                    .findSpaceIdsByOrganizationIdAndGroupId(organizationId, foreignGroup);

            // Assert: no space is found.
            assertThat(spacesOfTheGroup).isEmpty();
        }
    }

    private UUID insertOrganization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                id, "itest " + id);
        organizationIds.add(id);
        return id;
    }

    private UUID insertSpace(UUID organization, int position, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.chat_spaces (id, name, position, organization_id, deleted)
                VALUES (?, ?, ?, ?, ?)
                """, id, "space " + id, position, organization, deleted);
        return id;
    }

    private UUID insertGroup(UUID organization, boolean deleted) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO shrine.organization_groups (id, organization_id, name, type, deleted)
                VALUES (?, ?, ?, CAST('CUSTOM' AS shrine_organization_group_type_enum), ?)
                """, id, organization, "group " + id, deleted);
        return id;
    }

    private void insertSpaceGroupLink(UUID space, UUID groupId) {
        jdbc.update("INSERT INTO kazan.chat_space_organization_groups (id, space_id, group_id) VALUES (?, ?, ?)",
                UUID.randomUUID(), space, groupId);
    }
}
