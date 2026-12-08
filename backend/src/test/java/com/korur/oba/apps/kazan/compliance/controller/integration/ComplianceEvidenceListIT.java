package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
 * @updated 2026-12-07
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
        jdbcTemplate.update("UPDATE shrine.key_sequences SET counter = 9 WHERE organization_id = ? AND kind = 'EVIDENCE'",
                tenant.organization().getId());
        createdId(postAsAdmin(tenant, EVIDENCE, body("Pen test", "FILE", null, null, "2026-10-01")));
        return first;
    }

    // -------------------------------------------------------------------------
    // Tests
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("Listing the evidence register")
    class ListEvidence {

        @Test
        @DisplayName("Without a filter a member reads every item, the newest collection first and on the same date the higher number first")
        void noFilter_answersEveryItemNewestCollectionFirstThenHigherNumber() throws Exception {
            // Arrange: a new organization with the five seeded evidence items.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act: the member opens the evidence list without a filter.
            List<String> keysInListOrder = keys(tenant, "");

            // Assert: the items come back newest collection first, KEVD-04 before KEVD-02 on the shared date.
            assertThat(keysInListOrder).containsExactly("KEVD-04", "KEVD-02", "KEVD-03", "KEVD-01", "KEVD-10");
        }

        @Test
        @DisplayName("A key finds exactly its one item in any letter case, and KEVD-1 never finds KEVD-10")
        void keyFilter_isExactAndIgnoresLetterCase() throws Exception {
            // Arrange: a new organization with the five seeded evidence items.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act: the member looks up a key in lower case, a two-digit key and a key prefix.
            List<String> lowerCaseKeyMatches = keys(tenant, "?key=kevd-01");
            List<String> twoDigitKeyMatches = keys(tenant, "?key=KEVD-10");
            List<String> keyPrefixMatches = keys(tenant, "?key=KEVD-1");

            // Assert: the full keys find their item, the prefix finds nothing.
            assertThat(lowerCaseKeyMatches).containsExactly("KEVD-01");
            assertThat(twoDigitKeyMatches).containsExactly("KEVD-10");
            assertThat(keyPrefixMatches).isEmpty();
        }

        @Test
        @DisplayName("The search is trimmed, ignores letter case and matches part of the key or title, and treats percent and underscore as plain characters")
        void searchWords_matchKeyOrTitlePartlyAndTakeWildcardsLiterally() throws Exception {
            // Arrange: a new organization with the five seeded evidence items.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act: the member searches by a padded title word, a key prefix, a percent, an underscore and a word no item has.
            List<String> titleMatches = searchKeys(tenant, " AUDIT ");
            List<String> keyPrefixMatches = searchKeys(tenant, "kevd-1");
            List<String> percentMatches = searchKeys(tenant, "%");
            List<String> underscoreMatches = searchKeys(tenant, "_");
            List<String> noMatches = searchKeys(tenant, "nothing");

            // Assert: each search finds only the item whose key or title holds the text.
            assertThat(titleMatches).containsExactly("KEVD-01");
            assertThat(keyPrefixMatches).containsExactly("KEVD-10");
            assertThat(percentMatches).containsExactly("KEVD-02");
            assertThat(underscoreMatches).containsExactly("KEVD-03");
            assertThat(noMatches).isEmpty();
        }

        @Test
        @DisplayName("The type filter narrows the list alone and together with the search, so a reviewer can look at one kind of proof")
        void typeFilter_narrowsAloneAndWithTheSearch() throws Exception {
            // Arrange: a new organization with the five seeded evidence items.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act: the member filters by file, by backup run, by a type no item has, and by file with a search.
            List<String> fileItems = keys(tenant, "?type=FILE");
            List<String> backupRunItems = keys(tenant, "?type=BACKUP_RUN");
            List<String> ticketItems = keys(tenant, "?type=TICKET");
            List<String> fileItemsAboutReviews = keys(tenant, "?type=FILE&search=review");

            // Assert: each filter keeps only its items, in the default order.
            assertThat(fileItems).containsExactly("KEVD-04", "KEVD-01", "KEVD-10");
            assertThat(backupRunItems).containsExactly("KEVD-03");
            assertThat(ticketItems).isEmpty();
            assertThat(fileItemsAboutReviews).containsExactly("KEVD-04");
        }

        @Test
        @DisplayName("Sorting by title works both ways, sorting by key follows the number, and an unknown sort field keeps the default order")
        void sortByTitleOrKey_sortsAndAnUnknownSortFieldKeepsTheDefaultOrder() throws Exception {
            // Arrange: a new organization with the five seeded evidence items.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act: the member sorts by title both ways, by key and by a field that does not exist.
            List<String> titleAscending = keys(tenant, "?sortBy=title");
            List<String> titleDescending = keys(tenant, "?sortBy=title&sortDirection=desc");
            List<String> keyAscending = keys(tenant, "?sortBy=key");
            List<String> unknownSortField = keys(tenant, "?sortBy=nope");

            // Assert: each order is as expected, and the unknown field answers the newest collection first.
            assertThat(titleAscending).containsExactly("KEVD-02", "KEVD-04", "KEVD-01", "KEVD-03", "KEVD-10");
            assertThat(titleDescending).containsExactly("KEVD-10", "KEVD-03", "KEVD-01", "KEVD-04", "KEVD-02");
            assertThat(keyAscending).containsExactly("KEVD-01", "KEVD-02", "KEVD-03", "KEVD-04", "KEVD-10");
            assertThat(unknownSortField).containsExactly("KEVD-04", "KEVD-02", "KEVD-03", "KEVD-01", "KEVD-10");
        }

        @Test
        @DisplayName("A deleted item stays in the database for the audit trail but is left out of the list, the key filter, the search and the type filter")
        void deletedItem_isLeftOutOfEveryList() throws Exception {
            // Arrange: a new organization with the five seeded evidence items, of which the admin deletes KEVD-01.
            Tenant tenant = newTenant();
            String firstItem = seed(tenant);
            mockMvc.perform(in(tenant, delete(EVIDENCE + "/" + firstItem), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk());

            // Act: the member lists all items, looks up KEVD-01, searches its title and filters by its type.
            List<String> allItems = keys(tenant, "");
            List<String> deletedKeyMatches = keys(tenant, "?key=KEVD-01");
            List<String> deletedTitleMatches = searchKeys(tenant, "audit");
            List<String> fileItems = keys(tenant, "?type=FILE");

            // Assert: KEVD-01 shows up nowhere.
            assertThat(allItems).containsExactly("KEVD-04", "KEVD-02", "KEVD-03", "KEVD-10");
            assertThat(deletedKeyMatches).isEmpty();
            assertThat(deletedTitleMatches).isEmpty();
            assertThat(fileItems).containsExactly("KEVD-04", "KEVD-10");
        }
    }
}
