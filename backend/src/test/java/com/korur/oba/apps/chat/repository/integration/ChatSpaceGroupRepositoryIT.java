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
import com.korur.oba.apps.chat.repository.ChatSpaceGroupRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Runs the native query for the last position of a space's channel groups
 * against the Flyway-migrated PostgreSQL schema.
 *
 * Bigger picture:
 * A new group joins the end of its space's list, so the query must skip
 * deleted groups and the groups of other spaces, which a mock cannot check.
 * Each test creates its own organization and removes it in the cleanup, so a
 * database shared with a running backend is not disturbed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
class ChatSpaceGroupRepositoryIT extends ObaIntegrationTest {

    @Autowired
    private ChatSpaceGroupRepository chatSpaceGroupRepository;

    @Autowired
    private JdbcTemplate jdbc;

    private final List<UUID> organizationIds = new ArrayList<>();
    private UUID organizationId;
    private UUID spaceId;

    @BeforeEach
    void setUp() {
        organizationId = insertOrganization();
        spaceId = insertSpace(organizationId);
    }

    @AfterEach
    void cleanUp() {
        // Removing an organization removes its spaces and their groups with it.
        for (UUID id : organizationIds) {
            jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", id);
        }
    }

    @Nested
    @DisplayName("findLastPosition: the end of a space's group list")
    class FindLastPosition {

        @Test
        @DisplayName("The highest position among the space's live groups comes back")
        void liveGroups_giveTheirHighestPosition() {
            // Arrange: the space has live groups at positions 1 and 3.
            insertGroup(spaceId, 1, false);
            insertGroup(spaceId, 3, false);

            // Act: find the last position of the space.
            int lastPosition = chatSpaceGroupRepository.findLastPosition(spaceId);

            // Assert: 3.
            assertThat(lastPosition).isEqualTo(3);
        }

        @Test
        @DisplayName("A deleted group and a group of another space do not move the end")
        void deletedAndForeignGroups_areSkipped() {
            // Arrange
            // The space has a live group at position 2 and a deleted group at position 9.
            insertGroup(spaceId, 2, false);
            insertGroup(spaceId, 9, true);
            // Another space of the organization has a live group at position 7.
            insertGroup(insertSpace(organizationId), 7, false);

            // Act: find the last position of the space.
            int lastPosition = chatSpaceGroupRepository.findLastPosition(spaceId);

            // Assert: only the live group of this space counts.
            assertThat(lastPosition).isEqualTo(2);
        }

        @Test
        @DisplayName("A space without live groups gives 0")
        void spaceWithoutGroups_givesZero() {
            // Arrange: the space has only a deleted group.
            insertGroup(spaceId, 4, true);

            // Act: find the last position of the space.
            int lastPosition = chatSpaceGroupRepository.findLastPosition(spaceId);

            // Assert: 0.
            assertThat(lastPosition).isZero();
        }
    }

    // An organization of this test, removed again in the cleanup.
    private UUID insertOrganization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                id, "itest " + id);
        organizationIds.add(id);
        return id;
    }

    // A live space of the organization.
    private UUID insertSpace(UUID organization) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.chat_spaces (id, name, position, organization_id, deleted)
                VALUES (?, ?, 0, ?, false)
                """, id, "space " + id, organization);
        return id;
    }

    // A group of the space at the given position, live or deleted.
    private void insertGroup(UUID space, int position, boolean deleted) {
        jdbc.update("""
                INSERT INTO kazan.chat_space_groups (id, name, position, space_id, organization_id, deleted)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), "group " + position, position, space, organizationId, deleted);
    }
}
