package com.korur.oba.apps.skills.version.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 2. Third-party

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.support.AbstractVersionIT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Proves the stored provider shortcuts are gone from the migrated database: no skills.tool_links table, no
 * enum type behind its name column, so a release derives its links instead of reading rows.
 */
class ProviderShortcutTableRemovalIT extends AbstractVersionIT {

    @BeforeEach
    void setUp() {
        initTenant();
    }

    @Test
    void schema_afterMigrations_hasNoProviderShortcutsTable() {
        String table = jdbcTemplate.queryForObject("SELECT to_regclass('skills.tool_links')::text", String.class);
        Integer indexes = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_indexes WHERE schemaname = 'skills' AND tablename = 'tool_links'", Integer.class);

        assertNull(table, "the tool_links table is dropped");
        assertEquals(0, indexes, "its indexes went with it");
    }

    @Test
    void schema_afterMigrations_hasNoProviderShortcutNameEnum() {
        Integer types = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM pg_type WHERE typname = 'toollink_tool_link_name_enum'", Integer.class);

        assertEquals(0, types, "the enum type is dropped");
    }
}
