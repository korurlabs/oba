package com.korur.oba.apps.skills.guardrail.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.dao.DataAccessException;

// 3. Java SDK
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.render.dto.embedded.SourceFile;
import com.korur.oba.apps.skills.render.enums.FileMode;
import com.korur.oba.apps.skills.support.AbstractVersionIT;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The guardrail type migration on the migrated database: the new columns and enum types exist, the old deny
 * column is gone, a row must hold the fields of its type, and the guard that aborts the migration on a stored
 * guardrail raises when a row exists.
 */
class GuardrailTypesMigrationIT extends AbstractVersionIT {

    private static final String MIGRATION = "db/migration/V1_2_174__Kaya_Add_Guardrail_Types.sql";
    // The applied migration is history and still names the schema by its former name, which a later
    // migration renamed; the guard block is run against the schema as it is named today.
    private static final String APPLIED_SCHEMA_PREFIX = "kaya.";
    private static final String CURRENT_SCHEMA_PREFIX = "skills.";
    private static final String HOOK = "---\ntype: HOOK\ncategory: QUALITY\nevent: PRE_TOOL_USE\nmatcher: Bash\n"
            + "script: pre-bash.sh\n---\nChecks a Bash call.\n";

    private UUID guardrailId;

    @BeforeEach
    void setUp() {
        initTenant();
        UUID versionId = approvedVersion(insertPack(tenant.organization(), "guardrails"), 1);
        renderService.parse(tenant.organization().getId(), versionId, List.of(
                SourceFile.of(".agents/rules/guardrails/bash.md", FileMode.FILE, HOOK.getBytes(StandardCharsets.UTF_8))));
        guardrailId = jdbcTemplate.queryForObject("SELECT id FROM skills.guardrails WHERE version_id = ?", UUID.class, versionId);
    }

    @Test
    void schema_afterMigrations_hasTheTypeColumnsAndPatternsInPlaceOfDeny() {
        List<String> columns = jdbcTemplate.queryForList(
                "SELECT column_name FROM information_schema.columns WHERE table_schema = 'skills' AND table_name = 'guardrails'",
                String.class);

        assertTrue(columns.containsAll(List.of("type", "guard_type", "decision", "patterns", "event", "matcher", "script")),
                columns.toString());
        assertTrue(!columns.contains("deny"), columns.toString());
    }

    @Test
    void schema_afterMigrations_hasTheFourGuardrailEnumTypes() {
        Integer types = jdbcTemplate.queryForObject("SELECT count(*) FROM pg_type WHERE typname IN "
                + "('guardrail_guardrail_type_enum', 'guardrail_permission_guard_type_enum', "
                + "'guardrail_guardrail_decision_enum', 'guardrail_guardrail_hook_event_enum')", Integer.class);

        assertEquals(4, types);
    }

    @Test
    void guardrails_hookRowWithAGuardType_isRefusedByTheTypeFieldsCheck() {
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "UPDATE skills.guardrails SET guard_type = 'COMMAND'::guardrail_permission_guard_type_enum WHERE id = ?", guardrailId));
    }

    @Test
    void guardrails_hookRowWithoutAScript_isRefusedByTheTypeFieldsCheck() {
        assertThrows(DataAccessException.class, () -> jdbcTemplate.update(
                "UPDATE skills.guardrails SET script = NULL WHERE id = ?", guardrailId));
    }

    @Test
    void migration_guardBlockOverAStoredGuardrail_raisesAndNamesTheRowCount() throws IOException {
        String sql = new String(new ClassPathResource(MIGRATION).getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int start = sql.indexOf("DO $$");
        int end = sql.indexOf("$$;", start) + "$$;".length();
        String guardBlock = sql.substring(start, end).replace(APPLIED_SCHEMA_PREFIX, CURRENT_SCHEMA_PREFIX);

        DataAccessException failure = assertThrows(DataAccessException.class,
                () -> jdbcTemplate.execute(guardBlock));

        assertTrue(failure.getMostSpecificCause().getMessage().contains("skills.guardrails holds"),
                failure.getMostSpecificCause().getMessage());
    }
}
