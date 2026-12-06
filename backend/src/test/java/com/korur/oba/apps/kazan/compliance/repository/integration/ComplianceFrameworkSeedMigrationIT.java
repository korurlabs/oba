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
 * The seed of ISO/IEC 27001:2022 (V1_2_166) against the migrated database: one framework and the 93 Annex A
 * controls as requirements, 37/8/14/34 per theme, keyed by framework key and code, in document order, with
 * short titles and a description and guidance of our own for every requirement.
 */
class ComplianceFrameworkSeedMigrationIT extends ObaIntegrationTest {

    private static final String FRAMEWORK = "ISO27001:2022";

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

    @Test
    void seed_has93AnnexARequirementsPerTheme() {
        assertThat(countOf(null)).isEqualTo(93);
        assertThat(countOf("ORGANIZATIONAL")).isEqualTo(37);
        assertThat(countOf("PEOPLE")).isEqualTo(8);
        assertThat(countOf("PHYSICAL")).isEqualTo(14);
        assertThat(countOf("TECHNOLOGICAL")).isEqualTo(34);
    }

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

    @Test
    void seed_everyKeyIsFrameworkKeySlashCode() {
        assertThat(count("""
                SELECT count(*) FROM kazan.compliance_requirements r
                JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                WHERE f.key = ? AND r.key <> f.key || '/' || r.code
                """, FRAMEWORK)).isZero();
    }

    @Test
    void seed_sortOrderIsOneTo93InDocumentOrder() {
        List<String> codes = jdbcTemplate.queryForList("""
                SELECT r.code FROM kazan.compliance_requirements r
                JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                WHERE f.key = ? ORDER BY r.sort_order
                """, String.class, FRAMEWORK);
        List<Integer> orders = jdbcTemplate.queryForList("""
                SELECT r.sort_order FROM kazan.compliance_requirements r
                JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                WHERE f.key = ? ORDER BY r.sort_order
                """, Integer.class, FRAMEWORK);

        List<Integer> expectedOrders = new ArrayList<>();
        for (int order = 1; order <= 93; order++) {
            expectedOrders.add(order);
        }
        assertThat(orders).isEqualTo(expectedOrders);
        assertThat(codes.getFirst()).isEqualTo("A.5.1");
        assertThat(codes.get(36)).isEqualTo("A.5.37");
        assertThat(codes.get(37)).isEqualTo("A.6.1");
        assertThat(codes.get(71)).isEqualTo("A.8.13");
        assertThat(codes.getLast()).isEqualTo("A.8.34");
    }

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

    private long countOf(String theme) {
        return count("""
                SELECT count(*) FROM kazan.compliance_requirements r
                JOIN kazan.compliance_frameworks f ON f.id = r.framework_id
                WHERE f.key = ? AND (CAST(? AS text) IS NULL OR r.theme::text = ?)
                """, FRAMEWORK, theme, theme);
    }
}
