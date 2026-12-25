package com.korur.oba.apps.chat.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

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
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.apps.chat.repository.ChatSpaceOrganizationGroupRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Runs the queries and writes of space group assignments against the
 * Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * The queries join the access domain's group table and keep only live spaces,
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

    @Autowired
    private PlatformTransactionManager transactionManager;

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

    @Nested
    @DisplayName("findLiveOrganizationGroups: which groups may be assigned")
    class FindLiveOrganizationGroups {

        @Test
        @DisplayName("Only the live groups of the organization come back")
        void liveGroupsOfTheOrganization_comeBack() {
            // Arrange
            // A live group, a deleted group and a group of another organization, and an ID no group has.
            UUID liveGroup = insertGroup(organizationId, false);
            UUID deletedGroup = insertGroup(organizationId, true);
            UUID foreignGroup = insertGroup(insertOrganization(), false);
            UUID unknownGroup = UUID.randomUUID();

            // Act: ask which of them are live groups of the organization.
            List<UUID> liveGroups = chatSpaceOrganizationGroupRepository.findLiveOrganizationGroups(
                    organizationId, List.of(liveGroup, deletedGroup, foreignGroup, unknownGroup));

            // Assert: only the live group of the organization.
            assertThat(liveGroups).containsExactly(liveGroup);
        }
    }

    @Nested
    @DisplayName("countLiveGroupsBySpaceId: the groups that count toward a space's limit")
    class CountLiveGroupsBySpaceId {

        @Test
        @DisplayName("Only links to live groups of the space's organization count")
        void liveGroupsOfTheOrganization_count() {
            // Arrange
            // The space has two live groups of its organization.
            insertSpaceGroupLink(spaceId, insertGroup(organizationId, false));
            insertSpaceGroupLink(spaceId, insertGroup(organizationId, false));
            // It also has a link to a deleted group and to a group of another organization.
            insertSpaceGroupLink(spaceId, insertGroup(organizationId, true));
            insertSpaceGroupLink(spaceId, insertGroup(insertOrganization(), false));

            // Act: count the space's live groups.
            int groups = chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(spaceId);

            // Assert: only the two live groups of its organization count.
            assertThat(groups).isEqualTo(2);
        }

        @Test
        @DisplayName("A space without groups counts none")
        void spaceWithoutGroups_countsNone() {
            // Act: count the groups of a space that has none.
            int groups = chatSpaceOrganizationGroupRepository.countLiveGroupsBySpaceId(spaceId);

            // Assert: zero.
            assertThat(groups).isZero();
        }
    }

    @Nested
    @DisplayName("insertGroupsIfAbsent: assigning groups to a space in one statement")
    class InsertGroupsIfAbsent {

        @Test
        @DisplayName("Groups not assigned yet are assigned and counted")
        void newGroups_areAssigned() {
            // Arrange: two live groups, neither assigned to the space.
            UUID first = insertGroup(organizationId, false);
            UUID second = insertGroup(organizationId, false);

            // Act: assign both to the space.
            int inserted = inTransaction(() -> chatSpaceOrganizationGroupRepository.insertGroupsIfAbsent(spaceId,
                    List.of(first, second), null));

            // Assert: both are assigned, and both count as newly assigned.
            assertThat(inserted).isEqualTo(2);
            assertThat(countLinks(spaceId, first)).isEqualTo(1);
            assertThat(countLinks(spaceId, second)).isEqualTo(1);
        }

        @Test
        @DisplayName("A group assigned already stays assigned once and is not counted again")
        void assignedGroup_staysOnce() {
            // Arrange: one group is assigned to the space already, the other is not.
            UUID assigned = insertGroup(organizationId, false);
            UUID fresh = insertGroup(organizationId, false);
            insertSpaceGroupLink(spaceId, assigned);

            // Act: assign both to the space.
            int inserted = inTransaction(() -> chatSpaceOrganizationGroupRepository.insertGroupsIfAbsent(spaceId,
                    List.of(assigned, fresh), null));

            // Assert: only the fresh group counts, and the assigned one still has one link.
            assertThat(inserted).isEqualTo(1);
            assertThat(countLinks(spaceId, assigned)).isEqualTo(1);
            assertThat(countLinks(spaceId, fresh)).isEqualTo(1);
        }

        @Test
        @DisplayName("An ID that is no group is not assigned")
        void unknownGroup_isSkipped() {
            // Arrange: an ID no group has.
            UUID unknown = UUID.randomUUID();

            // Act: assign it to the space.
            int inserted = inTransaction(() -> chatSpaceOrganizationGroupRepository.insertGroupsIfAbsent(spaceId,
                    List.of(unknown), null));

            // Assert: nothing is assigned.
            assertThat(inserted).isZero();
            assertThat(countLinks(spaceId, unknown)).isZero();
        }
    }

    @Nested
    @DisplayName("deleteBySpaceIdAndGroupId: taking a group off a space")
    class DeleteBySpaceIdAndGroupId {

        @Test
        @DisplayName("An assigned group is taken off and the other groups stay")
        void assignedGroup_isTakenOff() {
            // Arrange: two groups are assigned to the space.
            UUID removedGroup = insertGroup(organizationId, false);
            UUID keptGroup = insertGroup(organizationId, false);
            insertSpaceGroupLink(spaceId, removedGroup);
            insertSpaceGroupLink(spaceId, keptGroup);

            // Act: take the first group off the space.
            int removed = inTransaction(() -> chatSpaceOrganizationGroupRepository.deleteBySpaceIdAndGroupId(
                    spaceId, removedGroup));

            // Assert: its link is gone, the other stays.
            assertThat(removed).isEqualTo(1);
            assertThat(countLinks(spaceId, removedGroup)).isZero();
            assertThat(countLinks(spaceId, keptGroup)).isEqualTo(1);
        }

        @Test
        @DisplayName("A group that is not assigned removes nothing")
        void unassignedGroup_removesNothing() {
            // Arrange: a live group of the organization, not assigned to the space.
            UUID groupId = insertGroup(organizationId, false);

            // Act: take it off the space.
            int removed = inTransaction(() -> chatSpaceOrganizationGroupRepository.deleteBySpaceIdAndGroupId(
                    spaceId, groupId));

            // Assert: no link is removed.
            assertThat(removed).isZero();
        }
    }

    /**
     * Runs a modifying repository call in its own transaction, as the services do.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param action the repository call
     * @return what the call returns
     */
    private <T> T inTransaction(Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> action.get());
    }

    // How many links assign the group to the space; the unique key allows at most one.
    private int countLinks(UUID space, UUID groupId) {
        return jdbc.queryForObject(
                "SELECT count(*) FROM kazan.chat_space_organization_groups WHERE space_id = ? AND group_id = ?",
                Integer.class, space, groupId);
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
