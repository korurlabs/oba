package com.korur.oba.apps.kazan.compliance.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

// 3. Java SDK
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;
import com.korur.oba.support.ScratchDatabases;

/**
 * Proves the data conversion of V1_2_160 (compliance controls get a key) on a scratch database: the schema
 * is migrated to 1.2.159, controls as they existed with a code at the start of the name are seeded, and the
 * migration is applied. It checks the numbering order, the keys, the stripped names, the rewritten
 * references in description and expected, the settings rows and the constraints that follow.
 *
 * The schema at 1.2.159 is built once for the class, and every test seeds and migrates its own copy of it on
 * the server of the application's database (see ScratchDatabases), so the database the application runs on
 * is never touched.
 */
class ComplianceControlKeyMigrationIT extends ObaIntegrationTest {

    private static final String BEFORE = "1.2.159";
    private static final String AFTER = "1.2.160";

    /**
     * The code families of production on 2026-12-05 in sort order, with the number of controls in each:
     * 88 controls in all.
     */
    private static final Map<String, Integer> PRODUCTION_FAMILIES = productionFamilies();

    private static ScratchDatabases databases;

    private String scratchName;
    private JdbcTemplate jdbc;
    private int clock;

    private static Map<String, Integer> productionFamilies() {
        Map<String, Integer> families = new LinkedHashMap<>();
        families.put("ID", 11);
        families.put("NE", 11);
        families.put("CP", 13);
        families.put("AP", 9);
        families.put("DA", 9);
        families.put("DV", 8);
        families.put("DS", 8);
        families.put("DR", 12);
        families.put("CO", 7);
        return families;
    }

    @BeforeAll
    static void createTemplate(@Autowired DataSourceProperties dataSource) throws SQLException {
        databases = ScratchDatabases.migratedTo(dataSource, BEFORE);
    }

    @AfterAll
    static void dropTemplate() throws SQLException {
        if (databases != null) {
            databases.close();
        }
    }

    @BeforeEach
    void createScratchDatabase() throws SQLException {
        scratchName = databases.createCopy();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(
                databases.urlOf(scratchName), databases.username(), databases.password()));
    }

    @AfterEach
    void dropScratchDatabase() throws SQLException {
        if (scratchName != null) {
            databases.drop(scratchName);
        }
    }

    private void migrate() {
        databases.migrate(scratchName, AFTER);
    }

    // ---- seeding helpers (the schema as of 1.2.159) ----

    private UUID organization() {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO shrine.organizations (id, name, status) VALUES (?, ?, 'ACTIVE')", id, "org " + id);
        return id;
    }

    /** Controls are created oldest first: each call is one second later than the previous. */
    private UUID control(UUID organization, String name, int sortOrder, String description, String expected) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO kazan.compliance_controls (id, organization_id, name, description, expected, weight,
                    sort_order, created_at)
                VALUES (?, ?, ?, ?, ?, 5, ?, TIMESTAMPTZ '2026-01-01 00:00:00+00' + (? * INTERVAL '1 second'))
                """, id, organization, name, description, expected, sortOrder, ++clock);
        return id;
    }

    private UUID control(UUID organization, String name, int sortOrder) {
        return control(organization, name, sortOrder, null, "expected");
    }

    private Map<String, Object> row(UUID control) {
        return jdbc.queryForMap("SELECT number, key, name, description, expected FROM kazan.compliance_controls "
                + "WHERE id = ?", control);
    }

    private Integer counterOf(UUID organization) {
        List<Integer> counters = jdbc.queryForList("SELECT control_key_counter FROM kazan.compliance_settings "
                + "WHERE organization_id = ?", Integer.class, organization);
        return counters.isEmpty() ? null : counters.get(0);
    }

    // ---- tests ----

    @Test
    void productionShapedControls_areNumberedInSortOrderAndLoseTheirCodes() {
        UUID organization = organization();
        Map<String, UUID> byCode = new LinkedHashMap<>();
        int sortOrder = 0;
        for (Map.Entry<String, Integer> family : PRODUCTION_FAMILIES.entrySet()) {
            for (int index = 1; index <= family.getValue(); index++) {
                String code = "%s-%02d".formatted(family.getKey(), index);
                byCode.put(code, control(organization, code + " Control " + code, ++sortOrder));
            }
        }
        jdbc.update("UPDATE kazan.compliance_controls SET description = 'Depends on DA-07 and NE-01.' WHERE id = ?",
                byCode.get("ID-03"));

        migrate();

        assertEquals(88, byCode.size());
        Map<String, Object> firstRow = row(byCode.get("ID-01"));
        assertEquals(1, firstRow.get("number"));
        assertEquals("KCTL-01", firstRow.get("key"));
        assertEquals("Control ID-01", firstRow.get("name"));
        assertEquals("KCTL-12", row(byCode.get("NE-01")).get("key"));
        assertEquals("KCTL-23", row(byCode.get("CP-01")).get("key"));
        assertEquals("KCTL-51", row(byCode.get("DA-07")).get("key"));
        assertEquals("KCTL-88", row(byCode.get("CO-07")).get("key"));
        assertEquals("Control DA-07", row(byCode.get("DA-07")).get("name"));
        assertEquals("Depends on KCTL-51 and KCTL-12.", row(byCode.get("ID-03")).get("description"));
        assertEquals(88, counterOf(organization));
    }

    @Test
    void numbering_followsSortOrderThenCreationThenIdPerOrganization() {
        UUID organizationA = organization();
        UUID organizationB = organization();
        UUID third = control(organizationA, "AA-03 Third", 5);
        UUID first = control(organizationA, "AA-01 First", 1);
        UUID secondCreatedLater = control(organizationA, "AA-02 Second", 1);
        UUID onlyOfB = control(organizationB, "BB-01 Only", 7);

        migrate();

        assertEquals("KCTL-01", row(first).get("key"));
        assertEquals("KCTL-02", row(secondCreatedLater).get("key"));
        assertEquals("KCTL-03", row(third).get("key"));
        assertEquals(3, row(third).get("number"));
        assertEquals("KCTL-01", row(onlyOfB).get("key"));
        assertEquals(3, counterOf(organizationA));
        assertEquals(1, counterOf(organizationB));
    }

    @Test
    void names_loseOnlyALeadingCodeOfTheExpectedShape() {
        UUID organization = organization();
        UUID twoLetters = control(organization, "DA-07 No immutable backups", 1);
        UUID threeLetters = control(organization, "ABC-12   Three letters", 2);
        UUID noCode = control(organization, "Plain name", 3);
        UUID fourLetters = control(organization, "ABCD-01 Four letters", 4);
        UUID threeDigits = control(organization, "DA-070 Three digits", 5);
        UUID noSpace = control(organization, "DA-08", 6);
        UUID codeInside = control(organization, "Covers DA-07 too", 7);

        migrate();

        assertEquals("No immutable backups", row(twoLetters).get("name"));
        assertEquals("Three letters", row(threeLetters).get("name"));
        assertEquals("Plain name", row(noCode).get("name"));
        assertEquals("ABCD-01 Four letters", row(fourLetters).get("name"));
        assertEquals("DA-070 Three digits", row(threeDigits).get("name"));
        assertEquals("DA-08", row(noSpace).get("name"));
        assertEquals("Covers DA-07 too", row(codeInside).get("name"));
    }

    @Test
    void references_areRewrittenAsWholeWordsWithinTheOrganizationOnly() {
        UUID organizationA = organization();
        UUID organizationB = organization();
        control(organizationA, "DA-07 Backups", 1);
        control(organizationA, "NE-01 Addresses", 2);
        UUID referrer = control(organizationA, "ID-03 Referrer", 3,
                "See DA-07, not DA-070, XDA-07 or ZZ-99.\nAlso (NE-01).", "DA-07 passes when NE-01 passes");
        UUID withoutDescription = control(organizationA, "ID-04 Quiet", 4, null, "Nothing to see");
        control(organizationB, "CP-01 Foreign", 1);
        UUID foreignReferrer = control(organizationB, "CP-02 Other", 2, "Unlike DA-07, see CP-01", "expected");

        migrate();

        assertEquals("See KCTL-01, not DA-070, XDA-07 or ZZ-99.\nAlso (KCTL-02).", row(referrer).get("description"));
        assertEquals("KCTL-01 passes when KCTL-02 passes", row(referrer).get("expected"));
        assertNull(row(withoutDescription).get("description"));
        assertEquals("Nothing to see", row(withoutDescription).get("expected"));
        assertEquals("Unlike DA-07, see KCTL-01", row(foreignReferrer).get("description"));
    }

    @Test
    void references_areReplacedOnceAndNeverChained() {
        UUID organization = organization();
        // KCTL-01 is written for AB-01; the text it lands in must not be scanned again.
        control(organization, "AB-01 One", 1);
        control(organization, "AB-02 Two", 2);
        UUID referrer = control(organization, "AB-03 Three", 3, "AB-02 AB-01 AB-02", "AB-01AB-02");

        migrate();

        assertEquals("KCTL-02 KCTL-01 KCTL-02", row(referrer).get("description"));
        assertEquals("AB-01AB-02", row(referrer).get("expected"), "not whole words, so not codes");
    }

    @Test
    void organizationWithoutControls_getsNoSettingsRow() {
        UUID empty = organization();

        migrate();

        assertNull(counterOf(empty));
    }

    @Test
    void afterTheMigration_numberAndKeyAreRequiredAndUniquePerOrganization() {
        UUID organization = organization();
        control(organization, "AA-01 First", 1);
        migrate();

        String insert = """
                INSERT INTO kazan.compliance_controls (id, organization_id, number, key, name, expected, weight)
                VALUES (?, ?, ?, ?, ?, 'expected', 5)
                """;
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update(insert, UUID.randomUUID(), organization, 1, "KCTL-99", "dup number"));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update(insert, UUID.randomUUID(), organization, 99, "KCTL-01", "dup key"));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update(insert, UUID.randomUUID(), organization, null, "KCTL-02", "no number"));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update(insert, UUID.randomUUID(), organization, 2, null, "no key"));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE kazan.compliance_settings SET control_key_prefix = 'kctl' "
                        + "WHERE organization_id = ?", organization));
    }
}
