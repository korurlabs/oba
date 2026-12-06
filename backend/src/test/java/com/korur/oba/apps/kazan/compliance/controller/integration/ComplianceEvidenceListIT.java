package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

/**
 * The evidence list against the migrated database: a member reads every live item of
 * the organization, newest collection first and then the higher number; the key filter
 * is exact and case ignored (KEVD-1 never finds KEVD-10); the search is partial over key
 * and title and takes the LIKE wildcards literally; the type filter narrows alone and
 * with the search; sortBy=title sorts, an unknown sortBy falls back to the default
 * order; and deleted evidence is never listed.
 */
class ComplianceEvidenceListIT extends AbstractComplianceRegisterIT {

    private static String body(String title, String type, String sourceField, UUID sourceId, String collectedAt) {
        String source = "";
        if (sourceField != null) {
            source = ",\"" + sourceField + "\":\"" + sourceId + "\"";
        }
        return """
                {"title":"%s","type":"%s","collectedAt":"%s"%s}""".formatted(title, type, collectedAt, source);
    }

    private List<String> keys(Tenant tenant, String query) throws Exception {
        return keysOf(mockMvc.perform(in(tenant, get(EVIDENCE + query), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andReturn());
    }

    /** Sends the search as a request parameter, so a % reaches the server unencoded. */
    private List<String> searchKeys(Tenant tenant, String search) throws Exception {
        return keysOf(mockMvc.perform(in(tenant, get(EVIDENCE).param("search", search),
                jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn());
    }

    private static List<String> keysOf(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.data[*].key");
    }

    /**
     * Items KEVD-01 "Audit logs" (FILE, 2026-11-01), KEVD-02 "100% reviewed" (PULL_REQUEST,
     * 2026-12-01), KEVD-03 "Backup_restore drill" (BACKUP_RUN, 2026-11-15), KEVD-04 "Access
     * review" (FILE, 2026-12-01) and KEVD-10 "Pen test" (FILE, 2026-10-01), so an exact key
     * differs from a partial one and two items share a collection date.
     *
     * @return the ID of KEVD-01
     */
    private String seed(Tenant tenant) throws Exception {
        String first = createdId(postAsAdmin(tenant, EVIDENCE, body("Audit logs", "FILE", null, null, "2026-11-01")));
        createdId(postAsAdmin(tenant, EVIDENCE, body("100% reviewed", "PULL_REQUEST", "pullRequestId",
                insertShare(tenant), "2026-12-01")));
        createdId(postAsAdmin(tenant, EVIDENCE, body("Backup_restore drill", "BACKUP_RUN", "backupRunId",
                insertRun(tenant).runId(), "2026-11-15")));
        createdId(postAsAdmin(tenant, EVIDENCE, body("Access review", "FILE", null, null, "2026-12-01")));
        jdbcTemplate.update("UPDATE kazan.compliance_settings SET evidence_key_counter = 9 WHERE organization_id = ?",
                tenant.organization().getId());
        createdId(postAsAdmin(tenant, EVIDENCE, body("Pen test", "FILE", null, null, "2026-10-01")));
        return first;
    }

    @Test
    void listEvidence_noFilter_answersEveryItemToAMemberNewestCollectionFirstThenHigherNumber() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "")).containsExactly("KEVD-04", "KEVD-02", "KEVD-03", "KEVD-01", "KEVD-10");
    }

    @Test
    void listEvidence_keyFilter_isExactAndCaseIgnored() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "?key=kevd-01")).containsExactly("KEVD-01");
        assertThat(keys(tenant, "?key=KEVD-10")).containsExactly("KEVD-10");
        assertThat(keys(tenant, "?key=KEVD-1")).isEmpty();
    }

    @Test
    void listEvidence_search_matchesKeyOrTitlePartiallyAndTakesWildcardsLiterally() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(searchKeys(tenant, " AUDIT ")).containsExactly("KEVD-01");
        assertThat(searchKeys(tenant, "kevd-1")).containsExactly("KEVD-10");
        assertThat(searchKeys(tenant, "%")).containsExactly("KEVD-02");
        assertThat(searchKeys(tenant, "_")).containsExactly("KEVD-03");
        assertThat(searchKeys(tenant, "nothing")).isEmpty();
    }

    @Test
    void listEvidence_typeFilter_narrowsAloneAndWithTheSearch() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "?type=FILE")).containsExactly("KEVD-04", "KEVD-01", "KEVD-10");
        assertThat(keys(tenant, "?type=BACKUP_RUN")).containsExactly("KEVD-03");
        assertThat(keys(tenant, "?type=TICKET")).isEmpty();
        assertThat(keys(tenant, "?type=FILE&search=review")).containsExactly("KEVD-04");
    }

    @Test
    void listEvidence_sortByTitle_sortsByTitleAndAnUnknownSortByFallsBackToTheDefault() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "?sortBy=title")).containsExactly("KEVD-02", "KEVD-04", "KEVD-01", "KEVD-03",
                "KEVD-10");
        assertThat(keys(tenant, "?sortBy=title&sortDirection=desc")).containsExactly("KEVD-10", "KEVD-03",
                "KEVD-01", "KEVD-04", "KEVD-02");
        assertThat(keys(tenant, "?sortBy=key")).containsExactly("KEVD-01", "KEVD-02", "KEVD-03", "KEVD-04",
                "KEVD-10");
        assertThat(keys(tenant, "?sortBy=nope")).containsExactly("KEVD-04", "KEVD-02", "KEVD-03", "KEVD-01",
                "KEVD-10");
    }

    @Test
    void listEvidence_deletedItem_isLeftOutOfEveryList() throws Exception {
        Tenant tenant = newTenant();
        String first = seed(tenant);

        mockMvc.perform(in(tenant, delete(EVIDENCE + "/" + first), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        assertThat(keys(tenant, "")).containsExactly("KEVD-04", "KEVD-02", "KEVD-03", "KEVD-10");
        assertThat(keys(tenant, "?key=KEVD-01")).isEmpty();
        assertThat(searchKeys(tenant, "audit")).isEmpty();
        assertThat(keys(tenant, "?type=FILE")).containsExactly("KEVD-04", "KEVD-10");
    }
}
