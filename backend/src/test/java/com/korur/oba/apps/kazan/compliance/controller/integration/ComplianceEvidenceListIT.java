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
 * Purpose:
 * Pins the evidence list against the migrated database: a member reads every live item of the organization,
 * newest collection first and then the higher number; the key filter is exact and case ignored (KEVD-1 never finds
 * KEVD-10); the search is partial over key and title and takes the LIKE wildcards literally; the type filter narrows
 * alone and with the search; sortBy=title sorts, an unknown sortBy falls back to the default order; and deleted
 * evidence is never listed.
 *
 * Bigger picture:
 * Before a certification audit an organization reviews its freshest proof first, so the default order puts the
 * newest collection on top, and a key cited in an audit must find exactly one item.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceEvidenceListIT extends AbstractComplianceRegisterIT {

    /**
     * Purpose:
     * Builds an evidence request with the given title, type, collection date and optional source field.
     *
     * Bigger picture:
     * The list tests seed items that differ in the fields they filter, sort and search on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param title the evidence title
     * @param type the evidence type
     * @param sourceField the JSON name of the source field, or null
     * @param sourceId the source ID
     * @param collectedAt the collection date
     * @return the JSON body
     */
    private static String body(String title, String type, String sourceField, UUID sourceId, String collectedAt) {
        String source = "";
        if (sourceField != null) {
            source = ",\"" + sourceField + "\":\"" + sourceId + "\"";
        }
        return """
                {"title":"%s","type":"%s","collectedAt":"%s"%s}""".formatted(title, type, collectedAt, source);
    }

    /**
     * Purpose:
     * Lists the evidence as the member with the given query string and reads the keys in order.
     *
     * Bigger picture:
     * Members read the register, so the list tests read as the member and compare keys.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @param query the query string, empty or starting with ?
     * @return the keys in list order
     * @throws Exception if the request cannot be performed
     */
    private List<String> keys(Tenant tenant, String query) throws Exception {
        return keysOf(mockMvc.perform(in(tenant, get(EVIDENCE + query), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andReturn());
    }

    /**
     * Purpose:
     * Lists the evidence as the member with the search as a request parameter and reads the keys in order.
     *
     * Bigger picture:
     * A % in a MockMvc URI template is encoded a second time, so the parameter form lets a literal % reach the
     * server.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @param search the search text
     * @return the keys in list order
     * @throws Exception if the request cannot be performed
     */
    private List<String> searchKeys(Tenant tenant, String search) throws Exception {
        return keysOf(mockMvc.perform(in(tenant, get(EVIDENCE).param("search", search),
                jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn());
    }

    /**
     * Purpose:
     * Reads the keys of the listed items from a list response.
     *
     * Bigger picture:
     * Keys are what people see and cite, so the list tests compare them rather than IDs.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param result the list response
     * @return the keys in list order
     * @throws Exception if the body cannot be read
     */
    private static List<String> keysOf(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.data[*].key");
    }

    /**
     * Purpose:
     * Seeds KEVD-01 "Audit logs" (FILE, 2026-11-01), KEVD-02 "100% reviewed" (PULL_REQUEST, 2026-12-01),
     * KEVD-03 "Backup_restore drill" (BACKUP_RUN, 2026-11-15), KEVD-04 "Access review" (FILE, 2026-12-01) and KEVD-10
     * "Pen test" (FILE, 2026-10-01).
     *
     * Bigger picture:
     * The counter is moved to 9 before the last item, so an exact key differs from a partial one; two items share a
     * collection date, so the tie-break on the number shows; the titles hold the LIKE wildcards % and _.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @return the ID of KEVD-01
     * @throws Exception if the request cannot be performed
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

    /**
     * Purpose:
     * Pins the default order: newest collection date first, and on the same date the higher number first.
     *
     * Bigger picture:
     * The freshest proof of a control matters most in a review, and the tie-break keeps the order stable.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void listEvidence_noFilter_answersEveryItemToAMemberNewestCollectionFirstThenHigherNumber() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "")).containsExactly("KEVD-04", "KEVD-02", "KEVD-03", "KEVD-01", "KEVD-10");
    }

    /**
     * Purpose:
     * Pins that kevd-01 and KEVD-10 each find their one item, while KEVD-1 finds nothing.
     *
     * Bigger picture:
     * A key lookup resolves one cited item, so it must never match a longer key that starts the same way.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void listEvidence_keyFilter_isExactAndCaseIgnored() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "?key=kevd-01")).containsExactly("KEVD-01");
        assertThat(keys(tenant, "?key=KEVD-10")).containsExactly("KEVD-10");
        assertThat(keys(tenant, "?key=KEVD-1")).isEmpty();
    }

    /**
     * Purpose:
     * Pins that the search is trimmed, case ignored and partial over key and title, and that % and _ match
     * only titles that hold them.
     *
     * Bigger picture:
     * People type free text into the search, so the LIKE wildcards must be escaped rather than match everything.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that the type filter narrows the list alone and together with the search, in the default order.
     *
     * Bigger picture:
     * Reviewers look at one kind of proof at a time, such as every backup run kept as evidence.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void listEvidence_typeFilter_narrowsAloneAndWithTheSearch() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "?type=FILE")).containsExactly("KEVD-04", "KEVD-01", "KEVD-10");
        assertThat(keys(tenant, "?type=BACKUP_RUN")).containsExactly("KEVD-03");
        assertThat(keys(tenant, "?type=TICKET")).isEmpty();
        assertThat(keys(tenant, "?type=FILE&search=review")).containsExactly("KEVD-04");
    }

    /**
     * Purpose:
     * Pins sortBy=title in both directions, sortBy=key by number, and that an unknown sortBy answers the
     * default order.
     *
     * Bigger picture:
     * Clients sort by the columns they show, and a stale sort key must not fail the list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that a deleted item is left out of the plain list, the key filter, the search and the type filter.
     *
     * Bigger picture:
     * A soft-deleted item stays in the database for the audit trail but no longer counts as proof.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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
