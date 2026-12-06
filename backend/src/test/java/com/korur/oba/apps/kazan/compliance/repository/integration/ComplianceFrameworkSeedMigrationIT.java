package com.korur.oba.apps.kazan.compliance.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.support.ObaIntegrationTest;

/**
 * Purpose:
 * Pins the seed of ISO/IEC 27001:2022 (V1_2_166) against the migrated database: one
 * framework and the 93 Annex A controls as requirements, 37/8/14/34 per theme, keyed
 * by framework key and code, whose natural order is the document order, with short
 * titles and a description and guidance of our own for every requirement.
 *
 * Bigger picture:
 * Requirements are global seed data that every organization's Statement of
 * Applicability is built on. Only a migration writes them, so this test against the
 * real schema is the check that the seed is complete and correct.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceFrameworkSeedMigrationIT extends ObaIntegrationTest {

    // The key of the seeded framework every query filters on.
    private static final String FRAMEWORK = "ISO27001:2022";

    /**
     * Purpose:
     * Checks that exactly one ISO/IEC 27001:2022 framework exists with its name, version, publisher and a description.
     *
     * Bigger picture:
     * The framework list and the requirement keys hang off this one row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void seed_hasOneFrameworkWithItsAttributes() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT name, version, publisher, description FROM kazan.compliance_frameworks WHERE key = ?",
                FRAMEWORK);

        assertThat(rows).hasSize(1);
        assertThat(rows.getFirst()).containsEntry("name", "ISO/IEC 27001").containsEntry("version", "2022")
                .containsEntry("publisher", "ISO/IEC");
        assertThat((String) rows.getFirst().get("description")).isNotBlank();
    }

    /**
     * Purpose:
     * Checks that the seed holds 93 requirements: 37 organizational, 8 people, 14 physical and 34 technological.
     *
     * Bigger picture:
     * These are the counts of Annex A; a missing control would hide a gap from the readiness score.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void seed_has93AnnexARequirementsPerTheme() {
        assertThat(countOf(null)).isEqualTo(93);
        assertThat(countOf("ORGANIZATIONAL")).isEqualTo(37);
        assertThat(countOf("PEOPLE")).isEqualTo(8);
        assertThat(countOf("PHYSICAL")).isEqualTo(14);
        assertThat(countOf("TECHNOLOGICAL")).isEqualTo(34);
    }

    /**
     * Purpose:
     * Checks that each requirement's theme matches its code family, A.5 to A.8.
     *
     * Bigger picture:
     * The theme filter of the requirement list relies on it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void seed_themeMatchesTheCodeFamily() {
        assertThat(count("""
                SELECT count(*) FROM kazan.compliance_requirements r
                JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                WHERE f.key = ? AND NOT (
                    (r.code LIKE 'A.5.%' AND r.theme = 'ORGANIZATIONAL')
                    OR (r.code LIKE 'A.6.%' AND r.theme = 'PEOPLE')
                    OR (r.code LIKE 'A.7.%' AND r.theme = 'PHYSICAL')
                    OR (r.code LIKE 'A.8.%' AND r.theme = 'TECHNOLOGICAL'))
                """, FRAMEWORK)).isZero();
    }

    /**
     * Purpose:
     * Checks that every requirement key is the framework key, a slash and the code.
     *
     * Bigger picture:
     * Clients look requirements up by this key, so its shape must hold for every row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void seed_everyKeyIsFrameworkKeySlashCode() {
        assertThat(count("""
                SELECT count(*) FROM kazan.compliance_requirements r
                JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                WHERE f.key = ? AND r.key <> f.key || '/' || r.code
                """, FRAMEWORK)).isZero();
    }

    /**
     * Purpose:
     * Checks that ordering by code is natural (A.5.9 before A.5.10) and equals the order of Annex A.
     *
     * Bigger picture:
     * The list has no stored position: the natural collation of the code column alone
     * must give the order an auditor reads in the standard.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void seed_orderByCodeIsNaturalAndMatchesTheDocumentOrder() {
        List<String> codes = jdbcTemplate.queryForList("""
                SELECT r.code FROM kazan.compliance_requirements r
                JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                WHERE f.key = ? ORDER BY r.code
                """, String.class, FRAMEWORK);

        List<String> expected = new ArrayList<>();
        addCodes(expected, "A.5.", 37);
        addCodes(expected, "A.6.", 8);
        addCodes(expected, "A.7.", 14);
        addCodes(expected, "A.8.", 34);
        assertThat(codes).isEqualTo(expected);
    }

    /**
     * Purpose:
     * Checks that every title is non-blank and at most 100 characters, and that A.8.13 is titled Information backup.
     *
     * Bigger picture:
     * The seed carries only the short control titles, never the copyrighted control text.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void seed_titlesAreShortTitlesOnly() {
        assertThat(count("""
                SELECT count(*) FROM kazan.compliance_requirements r
                JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                WHERE f.key = ? AND (length(r.title) > 100 OR btrim(r.title) = '')
                """, FRAMEWORK)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT title FROM kazan.compliance_requirements WHERE key = ?",
                String.class, FRAMEWORK + "/A.8.13")).isEqualTo("Information backup");
    }

    /**
     * Purpose:
     * Checks that every requirement has a non-blank description and guidance of at most
     * 600 characters, and that all 93 descriptions differ.
     *
     * Bigger picture:
     * Description and guidance are our own words per control, so no row may be empty or copied from another.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void seed_everyRequirementHasItsOwnDescriptionAndGuidance() {
        assertThat(count("""
                SELECT count(*) FROM kazan.compliance_requirements r
                JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                WHERE f.key = ? AND (btrim(r.description) = '' OR btrim(r.guidance) = ''
                    OR length(r.description) > 600 OR length(r.guidance) > 600)
                """, FRAMEWORK)).isZero();
        assertThat(count("""
                SELECT count(DISTINCT r.description) FROM kazan.compliance_requirements r
                JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                WHERE f.key = ?
                """, FRAMEWORK)).isEqualTo(93);
    }

    /**
     * Purpose:
     * Appends the codes prefix1 to prefixN to the list.
     *
     * Bigger picture:
     * Builds the expected document order of one Annex A clause.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param codes the list to append to
     * @param prefix the clause prefix, such as A.5.
     * @param last the number of the last control in the clause
     */
    private static void addCodes(List<String> codes, String prefix, int last) {
        for (int number = 1; number <= last; number++) {
            codes.add(prefix + number);
        }
    }

    /**
     * Purpose:
     * Counts the seeded requirements of a theme, or all of them when the theme is null.
     *
     * Bigger picture:
     * Keeps the per-theme counts to one query shape.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param theme the theme name, or null for every theme
     * @return the number of requirements
     */
    private long countOf(String theme) {
        return count("""
                SELECT count(*) FROM kazan.compliance_requirements r
                JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                WHERE f.key = ? AND (CAST(? AS text) IS NULL OR r.theme::text = ?)
                """, FRAMEWORK, theme, theme);
    }
}
