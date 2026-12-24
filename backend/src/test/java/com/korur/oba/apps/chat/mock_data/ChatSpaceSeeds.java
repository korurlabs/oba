package com.korur.oba.apps.chat.mock_data;

// 1. Framework-level
import org.springframework.jdbc.core.JdbcTemplate;

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * Stores chat spaces for integration tests that write channels with SQL.
 *
 * A general channel that is not a direct conversation must have a space
 * (chat_channels_space_ck), so a test that inserts one asks for the
 * organization's space first. The space is deleted with its organization.
 *
 * A seeded space carries the organization's Everyone group, as every
 * organization's space does after the migration, so every human member reads
 * its channels. The link is dated at the epoch, so unread counting starts at
 * each member's organization join, as it did before spaces.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public final class ChatSpaceSeeds {

    private ChatSpaceSeeds() {
    }

    /**
     * Returns the organization's first live space, storing one when it has
     * none, so every general channel a test inserts lands in the same space.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param jdbc           the template of the test database
     * @param organizationId ID of a stored organization
     * @return ID of the space
     */
    public static UUID defaultSpace(JdbcTemplate jdbc, UUID organizationId) {
        List<UUID> spaces = jdbc.queryForList("SELECT id FROM kazan.chat_spaces WHERE organization_id = ? "
                + "AND deleted = false ORDER BY position, created_at, id LIMIT 1", UUID.class, organizationId);
        // A space stored for an earlier channel of the test is used again.
        if (!spaces.isEmpty()) {
            return spaces.get(0);
        }
        UUID spaceId = UUID.randomUUID();
        jdbc.update("INSERT INTO kazan.chat_spaces (id, name, position, organization_id) VALUES (?, 'Team', 0, ?)",
                spaceId, organizationId);
        // The organization's Everyone group, stored when the test organization has none.
        jdbc.update("INSERT INTO shrine.organization_groups (organization_id, name, type) "
                + "SELECT ?, 'Everyone', 'EVERYONE'::shrine_organization_group_type_enum "
                + "WHERE NOT EXISTS (SELECT 1 FROM shrine.organization_groups WHERE organization_id = ? "
                + "AND type = 'EVERYONE'::shrine_organization_group_type_enum AND deleted = false)",
                organizationId, organizationId);
        jdbc.update("INSERT INTO kazan.chat_space_organization_groups (id, space_id, group_id, created_at, updated_at) "
                + "SELECT gen_random_uuid(), ?, g.id, TIMESTAMPTZ '1970-01-01 00:00:00+00', "
                + "TIMESTAMPTZ '1970-01-01 00:00:00+00' FROM shrine.organization_groups g "
                + "WHERE g.organization_id = ? AND g.type = 'EVERYONE'::shrine_organization_group_type_enum "
                + "AND g.deleted = false", spaceId, organizationId);
        return spaceId;
    }

    /**
     * Returns the space a channel of the given visibility and purpose needs:
     * the organization's first live space for a general channel that is not
     * a direct conversation, null for every other channel.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
     * @param jdbc           the template of the test database
     * @param organizationId ID of a stored organization
     * @param visibility     the channel's visibility, as stored
     * @param purpose        the channel's purpose, as stored
     * @return ID of the space, or null when the channel takes none
     */
    public static UUID spaceFor(JdbcTemplate jdbc, UUID organizationId, String visibility, String purpose) {
        // Direct conversations and purpose channels have no space.
        if ("DIRECT".equals(visibility) || !"GENERAL".equals(purpose)) {
            return null;
        }
        return defaultSpace(jdbc, organizationId);
    }
}
