package com.korur.oba.apps.kazan.compliance.repository.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
     * Groups the checks of the seeded framework row.
     *
     * Bigger picture:
     * The framework list and the requirement keys hang off this one row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    @DisplayName("The seeded ISO/IEC 27001:2022 framework")
    class SeededFramework {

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
        @DisplayName("Exactly one framework row exists, with its name, version, publisher and a description")
        void exactlyOneRow_hasItsAttributes() {
            // Arrange: the migration has run, so the seed is already in the database.

            // Act: the framework row is read by its key.
            List<Map<String, Object>> frameworkRows = jdbcTemplate.queryForList(
                    "SELECT name, version, publisher, description FROM kazan.compliance_frameworks WHERE key = ?",
                    FRAMEWORK);

            // Assert: one row, named ISO/IEC 27001, version 2022, published by ISO/IEC, with a description.
            assertThat(frameworkRows).hasSize(1);
            assertThat(frameworkRows.getFirst()).containsEntry("name", "ISO/IEC 27001").containsEntry("version", "2022")
                    .containsEntry("publisher", "ISO/IEC");
            assertThat((String) frameworkRows.getFirst().get("description")).isNotBlank();
        }
    }

    /**
     * Purpose:
     * Groups the checks of the seeded requirements.
     *
     * Bigger picture:
     * Requirements are global seed data that every organization's Statement of Applicability is built on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    @DisplayName("The seeded Annex A requirements")
    class SeededRequirements {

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
        @DisplayName("The seed holds the 93 Annex A controls: 37 organizational, 8 people, 14 physical and 34 technological")
        void perTheme_countsMatchAnnexA() {
            // Arrange: the migration has run, so the seed is already in the database.

            // Act: the requirements are counted in total and per theme.
            long allRequirements = countRequirementsOfTheme(null);
            long organizationalRequirements = countRequirementsOfTheme("ORGANIZATIONAL");
            long peopleRequirements = countRequirementsOfTheme("PEOPLE");
            long physicalRequirements = countRequirementsOfTheme("PHYSICAL");
            long technologicalRequirements = countRequirementsOfTheme("TECHNOLOGICAL");

            // Assert: the counts are those of Annex A.
            assertThat(allRequirements).isEqualTo(93);
            assertThat(organizationalRequirements).isEqualTo(37);
            assertThat(peopleRequirements).isEqualTo(8);
            assertThat(physicalRequirements).isEqualTo(14);
            assertThat(technologicalRequirements).isEqualTo(34);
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
        @DisplayName("Every requirement's theme matches its code family, A.5 to A.8")
        void theme_matchesTheCodeFamily() {
            // Arrange: the migration has run, so the seed is already in the database.

            // Act: the requirements whose theme does not fit their code family are counted.
            long requirementsWithAWrongTheme = count("""
                    SELECT count(*) FROM kazan.compliance_requirements r
                    JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                    WHERE f.key = ? AND NOT (
                        (r.code LIKE 'A.5.%' AND r.theme = 'ORGANIZATIONAL')
                        OR (r.code LIKE 'A.6.%' AND r.theme = 'PEOPLE')
                        OR (r.code LIKE 'A.7.%' AND r.theme = 'PHYSICAL')
                        OR (r.code LIKE 'A.8.%' AND r.theme = 'TECHNOLOGICAL'))
                    """, FRAMEWORK);

            // Assert: none does.
            assertThat(requirementsWithAWrongTheme).isZero();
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
        @DisplayName("Every requirement key is the framework key, a slash and the code")
        void key_isFrameworkKeySlashCode() {
            // Arrange: the migration has run, so the seed is already in the database.

            // Act: the requirements whose key has another shape are counted.
            long requirementsWithAWrongKey = count("""
                    SELECT count(*) FROM kazan.compliance_requirements r
                    JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                    WHERE f.key = ? AND r.key <> f.key || '/' || r.code
                    """, FRAMEWORK);

            // Assert: none does.
            assertThat(requirementsWithAWrongKey).isZero();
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
        @DisplayName("Ordering by code is natural, A.5.9 before A.5.10, and equals the document order of Annex A")
        void orderByCode_isNaturalAndMatchesTheDocumentOrder() {
            // Arrange
            // The document order of Annex A: clause 5 has 37 controls, clause 6 has 8, clause 7 has 14, clause 8 has 34.
            List<String> codesInDocumentOrder = new ArrayList<>();
            addTheCodesOfOneClause(codesInDocumentOrder, "A.5.", 37);
            addTheCodesOfOneClause(codesInDocumentOrder, "A.6.", 8);
            addTheCodesOfOneClause(codesInDocumentOrder, "A.7.", 14);
            addTheCodesOfOneClause(codesInDocumentOrder, "A.8.", 34);

            // Act: the codes are read ordered by the code column alone.
            List<String> codesInDatabaseOrder = jdbcTemplate.queryForList("""
                    SELECT r.code FROM kazan.compliance_requirements r
                    JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                    WHERE f.key = ? ORDER BY r.code
                    """, String.class, FRAMEWORK);

            // Assert: the database order is the document order.
            assertThat(codesInDatabaseOrder).isEqualTo(codesInDocumentOrder);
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
        @DisplayName("Every title is a short title of at most 100 characters, and A.8.13 is titled Information backup")
        void titles_areShortTitlesOnly() {
            // Arrange: the migration has run, so the seed is already in the database.

            // Act: the blank or overlong titles are counted, and the title of A.8.13 is read.
            long requirementsWithAWrongTitle = count("""
                    SELECT count(*) FROM kazan.compliance_requirements r
                    JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                    WHERE f.key = ? AND (length(r.title) > 100 OR btrim(r.title) = '')
                    """, FRAMEWORK);
            String backupTitle = jdbcTemplate.queryForObject("SELECT title FROM kazan.compliance_requirements WHERE key = ?",
                    String.class, FRAMEWORK + "/A.8.13");

            // Assert: no title is blank or too long, and A.8.13 carries its short title.
            assertThat(requirementsWithAWrongTitle).isZero();
            assertThat(backupTitle).isEqualTo("Information backup");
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
        @DisplayName("Every requirement has its own description and guidance, none empty or longer than 600 characters")
        void descriptionAndGuidance_areOurOwnWordsForEveryRequirement() {
            // Arrange: the migration has run, so the seed is already in the database.

            // Act: the requirements with an empty or overlong text are counted, and the distinct descriptions too.
            long requirementsWithAWrongText = count("""
                    SELECT count(*) FROM kazan.compliance_requirements r
                    JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                    WHERE f.key = ? AND (btrim(r.description) = '' OR btrim(r.guidance) = ''
                        OR length(r.description) > 600 OR length(r.guidance) > 600)
                    """, FRAMEWORK);
            long distinctDescriptions = count("""
                    SELECT count(DISTINCT r.description) FROM kazan.compliance_requirements r
                    JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                    WHERE f.key = ?
                    """, FRAMEWORK);

            // Assert: no text is empty or too long, and all 93 descriptions differ.
            assertThat(requirementsWithAWrongText).isZero();
            assertThat(distinctDescriptions).isEqualTo(93);
        }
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
    private static void addTheCodesOfOneClause(List<String> codes, String prefix, int last) {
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
    private long countRequirementsOfTheme(String theme) {
        return count("""
                SELECT count(*) FROM kazan.compliance_requirements r
                JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                WHERE f.key = ? AND (CAST(? AS text) IS NULL OR r.theme::text = ?)
                """, FRAMEWORK, theme, theme);
    }
}
