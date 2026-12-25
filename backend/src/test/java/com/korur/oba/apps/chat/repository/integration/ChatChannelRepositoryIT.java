package com.korur.oba.apps.chat.repository.integration;

// 1. Framework-level
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

// 4. Internal
import com.korur.oba.apps.chat.mock_data.ChatSpaceSeeds;
import com.korur.oba.apps.chat.repository.ChatChannelRepository;
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Runs the channel slug queries, the initial channel insert and the ungrouped and group
 * position queries against the Flyway-migrated PostgreSQL schema, because the native statements and
 * the partial unique index on the live slugs of an organization cannot be checked on a mock.
 *
 * Each test creates its own organization and removes it in the cleanup, which removes its
 * channels with it, so a database shared with a running backend is not disturbed.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
class ChatChannelRepositoryIT extends ObaIntegrationTest {

    @Autowired
    private ChatChannelRepository chatChannelRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    private final List<UUID> organizationIds = new ArrayList<>();

    /**
     * Runs a modifying repository call in its own transaction, as the services do.
     */
    private <T> T inTransaction(Supplier<T> action) {
        return new TransactionTemplate(transactionManager).execute(status -> action.get());
    }

    @AfterEach
    void cleanUp() {
        for (UUID id : organizationIds) {
            jdbc.update("DELETE FROM shrine.organizations WHERE id = ?", id);
        }
    }

    private UUID insertOrganization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')",
                id, "itest " + id);
        organizationIds.add(id);
        return id;
    }

    private void insertChannel(UUID organizationId, String name, String slug, boolean deleted) {
        jdbc.update("""
                INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, organization_id, deleted,
                                                 space_id)
                VALUES (?, ?, ?, 'TEXT', 'GENERAL', 'PUBLIC', ?, ?, ?)
                """, UUID.randomUUID(), name, slug, organizationId, deleted,
                ChatSpaceSeeds.defaultSpace(jdbc, organizationId));
    }

    @Test
    void insertInitialChannelsIfAbsent_emptyOrganization_createsGeneralUpdatesAndPrWithTheirSlugs() {
        UUID organizationId = insertOrganization();
        UUID spaceId = ChatSpaceSeeds.defaultSpace(jdbc, organizationId);

        int created = inTransaction(() -> chatChannelRepository.insertInitialChannelsIfAbsent(organizationId,
                spaceId));

        assertEquals(3, created);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT name, slug, purpose::text AS purpose, visibility::text AS visibility, space_id
                FROM kazan.chat_channels WHERE organization_id = ? ORDER BY created_at
                """, organizationId);
        assertEquals(List.of("General", "Updates", "Pull Requests"), rows.stream().map(row -> row.get("name")).toList());
        assertEquals(List.of("general", "updates", "pr"), rows.stream().map(row -> row.get("slug")).toList());
        assertEquals(List.of("GENERAL", "DAILY_UPDATES", "PULL_REQUESTS"),
                rows.stream().map(row -> row.get("purpose")).toList());
        assertTrue(rows.stream().allMatch(row -> "PUBLIC".equals(row.get("visibility"))));
        // Only General goes into the space; the purpose channels are read by every member.
        assertEquals(spaceId, rows.get(0).get("space_id"));
        assertNull(rows.get(1).get("space_id"));
        assertNull(rows.get(2).get("space_id"));
    }

    @Test
    void insertInitialChannelsIfAbsent_calledTwice_createsNothingTheSecondTime() {
        UUID organizationId = insertOrganization();
        UUID spaceId = ChatSpaceSeeds.defaultSpace(jdbc, organizationId);
        inTransaction(() -> chatChannelRepository.insertInitialChannelsIfAbsent(organizationId, spaceId));

        int second = inTransaction(() -> chatChannelRepository.insertInitialChannelsIfAbsent(organizationId,
                spaceId));

        assertEquals(0, second);
    }

    @Test
    void insertInitialChannelsIfAbsent_organizationWithAnyChannel_createsNothing() {
        UUID organizationId = insertOrganization();
        insertChannel(organizationId, "Custom", "custom", false);
        UUID spaceId = ChatSpaceSeeds.defaultSpace(jdbc, organizationId);

        int created = inTransaction(() -> chatChannelRepository.insertInitialChannelsIfAbsent(organizationId,
                spaceId));

        assertEquals(0, created);
    }

    @Test
    void existsByOrganizationIdAndSlug_liveChannel_isTrueOnlyInItsOrganization() {
        UUID organizationId = insertOrganization();
        UUID otherOrganizationId = insertOrganization();
        insertChannel(organizationId, "Release", "release", false);

        assertTrue(chatChannelRepository.existsByOrganizationIdAndSlug(organizationId, "release"));
        assertFalse(chatChannelRepository.existsByOrganizationIdAndSlug(otherOrganizationId, "release"));
    }

    @Test
    void existsByOrganizationIdAndSlug_deletedChannel_isFalse() {
        UUID organizationId = insertOrganization();
        insertChannel(organizationId, "Release", "release", true);

        assertFalse(chatChannelRepository.existsByOrganizationIdAndSlug(organizationId, "release"));
    }

    @Test
    void existsByOrganizationIdAndSlugAndIdNot_ownSlug_isFalse() {
        UUID organizationId = insertOrganization();
        UUID channelId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, organization_id, space_id)
                VALUES (?, 'Release', 'release', 'TEXT', 'GENERAL', 'PUBLIC', ?, ?)
                """, channelId, organizationId, ChatSpaceSeeds.defaultSpace(jdbc, organizationId));

        assertFalse(chatChannelRepository.existsByOrganizationIdAndSlugAndIdNot(organizationId, "release", channelId));
        assertTrue(chatChannelRepository.existsByOrganizationIdAndSlugAndIdNot(organizationId, "release",
                UUID.randomUUID()));
    }

    @Test
    void slugUniqueIndex_secondLiveChannelWithTheSlug_isRefusedButADeletedOneIsNot() {
        UUID organizationId = insertOrganization();
        insertChannel(organizationId, "Release", "release", true);
        insertChannel(organizationId, "Release", "release", false);

        assertThrows(org.springframework.dao.DuplicateKeyException.class,
                () -> insertChannel(organizationId, "Release again", "release", false));
    }

    @Nested
    @DisplayName("findLastGroupPosition: the end of a space group's channel list")
    class FindLastGroupPosition {

        @Test
        @DisplayName("The highest position among the group's live channels comes back")
        void liveChannels_giveTheirHighestPosition() {
            // Arrange: a group of the default space holds live channels at positions 2 and 5.
            UUID organizationId = insertOrganization();
            UUID spaceId = ChatSpaceSeeds.defaultSpace(jdbc, organizationId);
            UUID groupId = insertSpaceGroup(organizationId, spaceId);
            insertPlacedChannel(organizationId, spaceId, groupId, "design", 2, false);
            insertPlacedChannel(organizationId, spaceId, groupId, "mockups", 5, false);

            // Act: find the last position of the group.
            int lastPosition = chatChannelRepository.findLastGroupPosition(groupId);

            // Assert: 5.
            assertEquals(5, lastPosition);
        }

        @Test
        @DisplayName("A deleted channel of the group does not move the end")
        void deletedChannel_isSkipped() {
            // Arrange: the group holds a live channel at position 1 and a deleted one at position 8.
            UUID organizationId = insertOrganization();
            UUID spaceId = ChatSpaceSeeds.defaultSpace(jdbc, organizationId);
            UUID groupId = insertSpaceGroup(organizationId, spaceId);
            insertPlacedChannel(organizationId, spaceId, groupId, "design", 1, false);
            insertPlacedChannel(organizationId, spaceId, groupId, "old-design", 8, true);

            // Act: find the last position of the group.
            int lastPosition = chatChannelRepository.findLastGroupPosition(groupId);

            // Assert: only the live channel counts.
            assertEquals(1, lastPosition);
        }

        @Test
        @DisplayName("A channel of another group does not move the end")
        void channelOfAnotherGroup_isSkipped() {
            // Arrange: the group holds a channel at position 1, another group of the space one at position 6.
            UUID organizationId = insertOrganization();
            UUID spaceId = ChatSpaceSeeds.defaultSpace(jdbc, organizationId);
            UUID groupId = insertSpaceGroup(organizationId, spaceId);
            insertPlacedChannel(organizationId, spaceId, groupId, "design", 1, false);
            insertPlacedChannel(organizationId, spaceId, insertSpaceGroup(organizationId, spaceId), "sales", 6,
                    false);

            // Act: find the last position of the group.
            int lastPosition = chatChannelRepository.findLastGroupPosition(groupId);

            // Assert: only the channel of this group counts.
            assertEquals(1, lastPosition);
        }

        @Test
        @DisplayName("A group without live channels gives 0")
        void groupWithoutChannels_givesZero() {
            // Arrange: a group of the default space without channels.
            UUID organizationId = insertOrganization();
            UUID groupId = insertSpaceGroup(organizationId, ChatSpaceSeeds.defaultSpace(jdbc, organizationId));

            // Act: find the last position of the group.
            int lastPosition = chatChannelRepository.findLastGroupPosition(groupId);

            // Assert: 0.
            assertEquals(0, lastPosition);
        }
    }

    @Nested
    @DisplayName("findLastUngroupedPosition: the end of a space's ungrouped channel list")
    class FindLastUngroupedPosition {

        @Test
        @DisplayName("The highest position among the space's live ungrouped channels comes back")
        void liveUngroupedChannels_giveTheirHighestPosition() {
            // Arrange: the default space holds live ungrouped channels at positions 3 and 7.
            UUID organizationId = insertOrganization();
            UUID spaceId = ChatSpaceSeeds.defaultSpace(jdbc, organizationId);
            insertPlacedChannel(organizationId, spaceId, null, "design", 3, false);
            insertPlacedChannel(organizationId, spaceId, null, "mockups", 7, false);

            // Act: find the last ungrouped position of the space.
            int lastPosition = chatChannelRepository.findLastUngroupedPosition(spaceId);

            // Assert: 7.
            assertEquals(7, lastPosition);
        }

        @Test
        @DisplayName("A deleted ungrouped channel does not move the end")
        void deletedChannel_isSkipped() {
            // Arrange: the default space holds a live ungrouped channel at 2 and a deleted one at 9.
            UUID organizationId = insertOrganization();
            UUID spaceId = ChatSpaceSeeds.defaultSpace(jdbc, organizationId);
            insertPlacedChannel(organizationId, spaceId, null, "design", 2, false);
            insertPlacedChannel(organizationId, spaceId, null, "old-design", 9, true);

            // Act: find the last ungrouped position of the space.
            int lastPosition = chatChannelRepository.findLastUngroupedPosition(spaceId);

            // Assert: only the live channel counts.
            assertEquals(2, lastPosition);
        }

        @Test
        @DisplayName("A channel in a group of the space does not move the end")
        void groupedChannel_isSkipped() {
            // Arrange: the default space holds an ungrouped channel at 2 and a grouped one at 6.
            UUID organizationId = insertOrganization();
            UUID spaceId = ChatSpaceSeeds.defaultSpace(jdbc, organizationId);
            insertPlacedChannel(organizationId, spaceId, null, "design", 2, false);
            insertPlacedChannel(organizationId, spaceId, insertSpaceGroup(organizationId, spaceId), "sales", 6,
                    false);

            // Act: find the last ungrouped position of the space.
            int lastPosition = chatChannelRepository.findLastUngroupedPosition(spaceId);

            // Assert: only the ungrouped channel counts.
            assertEquals(2, lastPosition);
        }

        @Test
        @DisplayName("An ungrouped channel of another space does not move the end")
        void channelOfAnotherSpace_isSkipped() {
            // Arrange: the default space holds an ungrouped channel at 2, another space one at 8.
            UUID organizationId = insertOrganization();
            UUID spaceId = ChatSpaceSeeds.defaultSpace(jdbc, organizationId);
            insertPlacedChannel(organizationId, spaceId, null, "design", 2, false);
            insertPlacedChannel(organizationId, insertSpace(organizationId), null, "support", 8, false);

            // Act: find the last ungrouped position of the default space.
            int lastPosition = chatChannelRepository.findLastUngroupedPosition(spaceId);

            // Assert: only the channel of the default space counts.
            assertEquals(2, lastPosition);
        }

        @Test
        @DisplayName("A space without live ungrouped channels gives 0")
        void spaceWithoutUngroupedChannels_givesZero() {
            // Arrange: a new space without channels.
            UUID organizationId = insertOrganization();
            UUID spaceId = insertSpace(organizationId);

            // Act: find the last ungrouped position of the space.
            int lastPosition = chatChannelRepository.findLastUngroupedPosition(spaceId);

            // Assert: 0.
            assertEquals(0, lastPosition);
        }
    }

    // A live space of the organization next to its default space.
    private UUID insertSpace(UUID organizationId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.chat_spaces (id, name, position, organization_id, deleted)
                VALUES (?, ?, 0, ?, false)
                """, id, "space " + id, organizationId);
        return id;
    }

    // A live group of the space.
    private UUID insertSpaceGroup(UUID organizationId, UUID spaceId) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.chat_space_groups (id, name, position, space_id, organization_id)
                VALUES (?, ?, 1, ?, ?)
                """, id, "group " + id, spaceId, organizationId);
        return id;
    }

    // A channel of the space at the given position, in the group or ungrouped when groupId is null.
    private void insertPlacedChannel(UUID organizationId, UUID spaceId, UUID groupId, String slug, int position,
                                     boolean deleted) {
        jdbc.update("""
                INSERT INTO kazan.chat_channels (id, name, slug, type, purpose, visibility, organization_id, deleted,
                                                 space_id, space_group_id, position)
                VALUES (?, ?, ?, 'TEXT', 'GENERAL', 'PUBLIC', ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), slug, slug, organizationId, deleted, spaceId, groupId, position);
    }
}
