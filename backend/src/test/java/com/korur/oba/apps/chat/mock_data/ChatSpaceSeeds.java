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
