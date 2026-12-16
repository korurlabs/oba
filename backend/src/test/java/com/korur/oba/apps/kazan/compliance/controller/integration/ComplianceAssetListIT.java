package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Purpose:
 * Pins the asset list against the migrated database: a member reads every asset of the organization by number;
 * the key filter is exact and case ignored (KAST-1 never finds KAST-10); the search is partial over key and name and
 * takes the LIKE wildcards literally; the category and status filters narrow alone and combined; inventory=true keeps
 * only hand-made assets and IN_SCOPE finds; partOfAssetId lists the parts of one asset; missing compares each find
 * with the last successful sync of its own source; ownerId keeps the assets of one member, and every row and the
 * detail name the owner with the owner's positions; every row counts its parts and missing parts; sortBy=name sorts,
 * and an unknown sortBy falls back to the default order; the list is paged with page and amount.
 *
 * Bigger picture:
 * The asset inventory is where an organization finds the scope of its ISMS, so a key cited in an audit must find
 * exactly one asset and a typed search must never turn into a pattern.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-16
 */
@DisplayName("Asset inventory list")
class ComplianceAssetListIT extends AbstractComplianceRegisterIT {

    /**
     * Purpose:
     * Builds an asset request with the given name, category and status, owned by the tenant's OWNER; a RETIRED
     * asset gets a reason.
     *
     * Bigger picture:
     * The list tests seed assets that differ only in the fields they filter, sort and search on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-16
     * @param tenant the organization, whose OWNER member owns the asset
     * @param name the asset name
     * @param category the asset category
     * @param status the asset status
     * @return the JSON body
     */
    private static String body(Tenant tenant, String name, String category, String status) {
        String reason = "null";
        if ("RETIRED".equals(status)) {
            reason = "\"Replaced\"";
        }
        return """
                {"name":"%s","category":"%s","ownerId":"%s","location":"Azure",
                 "confidentiality":"HIGH","integrity":"HIGH","availability":"LOW","status":"%s",
                 "retirementReason":%s}""".formatted(name, category, tenant.owner().getUser().getId(), status,
                reason);
    }

    /**
     * Purpose:
     * Lists the assets as the member with the given query string and reads their keys in order.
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
        return keysOf(mockMvc.perform(in(tenant, get(ASSETS + query), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andReturn());
    }

    /**
     * Purpose:
     * Lists the assets as the member with the search as a request parameter and reads their keys in order.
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
        return keysOf(mockMvc.perform(in(tenant, get(ASSETS).param("search", search),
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
     * Seeds KAST-01 "AKS cluster" (INFRASTRUCTURE, ACTIVE), KAST-02 "100% uptime monitor" (SOFTWARE, ACTIVE),
     * KAST-03 "Backup_vault" (INFRASTRUCTURE, RETIRED) and KAST-10 "Laptop" (HARDWARE, ACTIVE).
     *
     * Bigger picture:
     * The counter is moved to 9 before the last asset, so an exact key differs from a partial one, and the names
     * hold the LIKE wildcards % and _.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @throws Exception if the request cannot be performed
     */
    private void seed(Tenant tenant) throws Exception {
        // 1. Create KAST-01 to KAST-03; two names hold the LIKE wildcards % and _.
        createdId(postAsAdmin(tenant, ASSETS, body(tenant, "AKS cluster", "INFRASTRUCTURE", "ACTIVE")));
        createdId(postAsAdmin(tenant, ASSETS, body(tenant, "100% uptime monitor", "SOFTWARE", "ACTIVE")));
        createdId(postAsAdmin(tenant, ASSETS, body(tenant, "Backup_vault", "INFRASTRUCTURE", "RETIRED")));

        // 2. Move the counter to 9, so the next key is KAST-10 and starts like KAST-1.
        jdbcTemplate.update("UPDATE shrine.key_sequences SET counter = 9 WHERE organization_id = ? AND kind = 'ASSET'",
                tenant.organization().getId());

        // 3. Create KAST-10.
        createdId(postAsAdmin(tenant, ASSETS, body(tenant, "Laptop", "HARDWARE", "ACTIVE")));
    }

    /**
     * Purpose:
     * Turns the stored asset with this key into an Azure find in the given review state, keeping its key.
     *
     * Bigger picture:
     * A sync stores finds without a key, and only a review gives one; writing the row directly lets the inventory
     * test hold a find in every review state next to a hand-made asset, each with a key the test can compare.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param tenant the organization and its members
     * @param key the key of the stored asset
     * @param discoveryStatus the review state of the find
     */
    private void turnIntoAnAzureFind(Tenant tenant, String key, String discoveryStatus) {
        // An ignored find must carry the reviewer's note.
        String reviewNote = null;
        if ("IGNORED".equals(discoveryStatus)) {
            reviewNote = "Test cluster, out of scope";
        }
        jdbcTemplate.update("UPDATE kazan.compliance_assets SET source = 'AZURE', "
                + "discovery_status = ?::kazan_compliance_asset_discovery_status_enum, "
                + "resource_type = 'AZURE_AKS_CLUSTER', external_id = key, first_seen_at = now(), "
                + "last_seen_at = now(), review_note = ? WHERE organization_id = ? AND key = ?",
                discoveryStatus, reviewNote, tenant.organization().getId(), key);
    }

    /**
     * Purpose:
     * Turns the stored asset with this key into a GitHub repository find linked to another asset, last seen at the
     * given time, keeping its key; its external id is repo- and the key in lower case, such as repo-kast-02.
     *
     * Bigger picture:
     * Writing the row directly sets the last-seen time a real sync would have stamped, so the missing tests control
     * exactly which finds the last complete sync saw.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param tenant the organization and its members
     * @param key the key of the stored asset
     * @param parentKey the key of the asset it becomes part of
     * @param lastSeenAt when a sync last saw it
     */
    private void turnIntoALinkedRepository(Tenant tenant, String key, String parentKey, Instant lastSeenAt) {
        jdbcTemplate.update("UPDATE kazan.compliance_assets SET source = 'GITHUB', discovery_status = 'LINKED', "
                + "resource_type = 'GITHUB_REPOSITORY', external_id = 'repo-' || lower(key), first_seen_at = ?, "
                + "last_seen_at = ?, "
                + "part_of_asset_id = (SELECT p.id FROM kazan.compliance_assets p WHERE p.organization_id = ? "
                + "AND p.key = ?) WHERE organization_id = ? AND key = ?",
                Timestamp.from(lastSeenAt), Timestamp.from(lastSeenAt), tenant.organization().getId(), parentKey,
                tenant.organization().getId(), key);
    }

    /**
     * Purpose:
     * Records that the organization's GitHub source last read everything at the given time.
     *
     * Bigger picture:
     * A find counts as missing only against the last successful sync of its own source.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param tenant the organization and its members
     * @param lastSucceededAt the start of the last complete sync
     */
    private void githubLastSucceededAt(Tenant tenant, Instant lastSucceededAt) {
        jdbcTemplate.update("INSERT INTO kazan.compliance_discovery_sources (organization_id, source, last_run_at, "
                + "last_succeeded_at) VALUES (?, 'GITHUB', ?, ?)", tenant.organization().getId(),
                Timestamp.from(lastSucceededAt), Timestamp.from(lastSucceededAt));
    }

    /**
     * Purpose:
     * Seeds the inventory, then makes KAST-02 and KAST-03 GitHub repositories that are part of KAST-01: KAST-02 seen
     * by the last complete GitHub sync, KAST-03 last seen the day before; KAST-10 stays hand-made.
     *
     * Bigger picture:
     * One hand-made parent with a present and a missing part covers the missing flag, the missing filter and the part
     * counts in one setup.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param tenant the organization and its members
     * @throws Exception if the request cannot be performed
     */
    private void seedTwoRepositoriesOfKast01OneMissing(Tenant tenant) throws Exception {
        Instant lastGithubSuccess = Instant.parse("2026-12-08T05:00:00Z");
        seed(tenant);
        githubLastSucceededAt(tenant, lastGithubSuccess);
        turnIntoALinkedRepository(tenant, "KAST-02", "KAST-01", lastGithubSuccess);
        turnIntoALinkedRepository(tenant, "KAST-03", "KAST-01", Instant.parse("2026-12-07T05:00:00Z"));
    }

    /**
     * Purpose:
     * Seeds the inventory, names the tenant's OWNER Ada, a CISO, hands KAST-02 to the ADMIN and turns KAST-10 into a
     * NEW Azure find without an owner.
     *
     * Bigger picture:
     * Two owners and an unowned find cover the owner filter, the owner and positions of each row and the empty
     * owner of a find not yet in scope in one setup.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-16
     * @updated 2026-12-16
     * @param tenant the organization and its members
     * @throws Exception if the request cannot be performed
     */
    private void seedTwoOwnersAndAnUnownedFind(Tenant tenant) throws Exception {
        seed(tenant);
        jdbcTemplate.update("UPDATE shrine.users SET first_name = 'Ada', last_name = 'Lovelace' WHERE id = ?",
                tenant.owner().getUser().getId());
        jdbcTemplate.update("INSERT INTO shrine.organization_member_positions (member_id, position) "
                + "VALUES (?, 'CISO'::shrine_organization_member_position_enum)", tenant.owner().getId());
        jdbcTemplate.update("UPDATE kazan.compliance_assets SET owner_id = ? WHERE organization_id = ? "
                + "AND key = 'KAST-02'", tenant.admin().getUser().getId(), tenant.organization().getId());
        turnIntoAnAzureFind(tenant, "KAST-10", "NEW");
        jdbcTemplate.update("UPDATE kazan.compliance_assets SET owner_id = NULL WHERE organization_id = ? "
                + "AND key = 'KAST-10'", tenant.organization().getId());
    }

    /**
     * Purpose:
     * Pins GET /kazan/compliance/assets: the key filter, the search, the category and status filters and the sort
     * narrow and order the inventory; the page and amount select a slice of the filtered and sorted inventory, the
     * pagination block counts every match, a page past the end is empty, and out-of-range values are refused.
     *
     * Bigger picture:
     * A discovery sync can bring hundreds of assets, so the inventory screen reads it a page at a time and offers the
     * other pages from the total, while a key cited in an audit must find exactly one asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Listing the asset inventory")
    class ListAssets {

        @Test
        @DisplayName("A member reads every asset of the organization, ordered by number")
        void noFilter_answersEveryAssetToAMemberByNumber() throws Exception {
            // Arrange: the organization has the four seeded assets.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act: a member lists the assets without a filter.
            List<String> listedKeys = keys(tenant, "");

            // Assert: every asset comes back in key order, so the inventory reads the way it was built.
            assertThat(listedKeys).containsExactly("KAST-01", "KAST-02", "KAST-03", "KAST-10");
        }

        @Test
        @DisplayName("The key filter is exact and case ignored, so KAST-1 never finds KAST-10")
        void keyFilter_isExactAndCaseIgnored() throws Exception {
            // Arrange: the organization has the four seeded assets, among them KAST-10.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act
            // A member looks up kast-10 in lower case.
            List<String> lowerCaseMatch = keys(tenant, "?key=kast-10");
            // A member looks up KAST-1, which only starts KAST-10.
            List<String> prefixMatch = keys(tenant, "?key=KAST-1");
            // A member looks up a key no asset has.
            List<String> unknownMatch = keys(tenant, "?key=KAST-99");

            // Assert
            // The lower-case key finds KAST-10 only.
            assertThat(lowerCaseMatch).containsExactly("KAST-10");
            // A key that only starts a longer key finds nothing.
            assertThat(prefixMatch).isEmpty();
            // An unknown key finds nothing.
            assertThat(unknownMatch).isEmpty();
        }

        @Test
        @DisplayName("The search is trimmed, case ignored and partial over key and name, and takes % and _ literally")
        void search_matchesKeyOrNamePartiallyAndTakesWildcardsLiterally() throws Exception {
            // Arrange: the organization has the four seeded assets, whose names hold % and _.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act
            // A member searches a part of a name, in upper case with surrounding spaces.
            List<String> nameMatch = searchKeys(tenant, " CLUSTER ");
            // A member searches a part of a key.
            List<String> keyMatch = searchKeys(tenant, "kast-1");
            // A member searches the LIKE wildcards on their own.
            List<String> percentMatch = searchKeys(tenant, "%");
            List<String> underscoreMatch = searchKeys(tenant, "_");
            // A member searches text no asset holds.
            List<String> noMatch = searchKeys(tenant, "nothing");

            // Assert
            // The trimmed name part finds the AKS cluster.
            assertThat(nameMatch).containsExactly("KAST-01");
            // The key part finds KAST-10.
            assertThat(keyMatch).containsExactly("KAST-10");
            // The wildcards match only the names that hold them.
            assertThat(percentMatch).containsExactly("KAST-02");
            assertThat(underscoreMatch).containsExactly("KAST-03");
            // Text no asset holds finds nothing.
            assertThat(noMatch).isEmpty();
        }

        @Test
        @DisplayName("The category and status filters narrow the list alone and together, and a category without assets answers an empty list")
        void categoryAndStatusFilters_narrowAloneAndCombined() throws Exception {
            // Arrange: the organization has the four seeded assets in three categories, one of them RETIRED.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act
            // A member filters by category, by status, and by both.
            List<String> byCategory = keys(tenant, "?category=INFRASTRUCTURE");
            List<String> byStatus = keys(tenant, "?status=RETIRED");
            List<String> byCategoryAndStatus = keys(tenant, "?category=INFRASTRUCTURE&status=ACTIVE");
            // A member filters by a category no asset has.
            List<String> byEmptyCategory = keys(tenant, "?category=ACCOUNT");

            // Assert
            // Each filter narrows the list on its own.
            assertThat(byCategory).containsExactly("KAST-01", "KAST-03");
            assertThat(byStatus).containsExactly("KAST-03");
            // The two filters combine.
            assertThat(byCategoryAndStatus).containsExactly("KAST-01");
            // A category without assets answers an empty list.
            assertThat(byEmptyCategory).isEmpty();
        }

        @Test
        @DisplayName("sortBy=name sorts by name both ways, sortBy=key sorts by number, and an unknown sortBy falls back to the default order")
        void sortByName_sortsByNameAndAnUnknownSortByFallsBackToTheDefault() throws Exception {
            // Arrange: the organization has the four seeded assets.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act
            // A member sorts by name ascending and descending.
            List<String> byNameAscending = keys(tenant, "?sortBy=name");
            List<String> byNameDescending = keys(tenant, "?sortBy=name&sortDirection=desc");
            // A member sorts by key descending.
            List<String> byKeyDescending = keys(tenant, "?sortBy=key&sortDirection=desc");
            // A member sends a sort key the list does not know, as a stale client would.
            List<String> byUnknownSort = keys(tenant, "?sortBy=nope");

            // Assert
            // The name sort orders by name in both directions.
            assertThat(byNameAscending).containsExactly("KAST-02", "KAST-01", "KAST-03", "KAST-10");
            assertThat(byNameDescending).containsExactly("KAST-10", "KAST-03", "KAST-01", "KAST-02");
            // The key sort orders by number, so KAST-10 comes before KAST-03.
            assertThat(byKeyDescending).containsExactly("KAST-10", "KAST-03", "KAST-02", "KAST-01");
            // The unknown sort key answers the default order instead of failing.
            assertThat(byUnknownSort).containsExactly("KAST-01", "KAST-02", "KAST-03", "KAST-10");
        }

        /**
         * Purpose:
         * Pins that a page holds its slice in the requested order and the pagination block counts every match.
         *
         * Bigger picture:
         * The screen shows one page and offers the others from the total.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("A page holds its slice of the inventory in order, and the total counts every asset")
        void pageOfTwo_holdsItsSliceAndCountsEveryAsset() throws Exception {
            // Arrange
            // The organization has the four seeded assets.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act: a member reads the first and the second page of two.
            MvcResult firstPage = mockMvc.perform(in(tenant, get(ASSETS + "?page=1&amount=2"),
                    jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn();
            MvcResult secondPage = mockMvc.perform(in(tenant, get(ASSETS + "?page=2&amount=2"),
                    jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn();

            // Assert: the pages split the inventory by number, and both count four assets.
            assertThat(keysOf(firstPage)).containsExactly("KAST-01", "KAST-02");
            assertThat(keysOf(secondPage)).containsExactly("KAST-03", "KAST-10");
            assertThat(totalOf(firstPage)).isEqualTo(4);
            assertThat(totalOf(secondPage)).isEqualTo(4);
        }

        /**
         * Purpose:
         * Pins that the filters and the sort apply before the paging, and the total counts only the matches.
         *
         * Bigger picture:
         * A filtered inventory must page through the matches only, or the screen would offer empty pages.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("Filters and sort apply before the paging, and the total counts only the matches")
        void filterAndSort_applyBeforeThePaging() throws Exception {
            // Arrange
            // The organization has the four seeded assets, three of them ACTIVE.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act: a member reads the first page of one of the ACTIVE assets, sorted by name descending.
            MvcResult page = mockMvc.perform(in(tenant,
                    get(ASSETS + "?status=ACTIVE&sortBy=name&sortDirection=desc&page=1&amount=1"),
                    jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn();

            // Assert: the page holds the last ACTIVE asset by name, and the total counts the three ACTIVE ones.
            assertThat(keysOf(page)).containsExactly("KAST-10");
            assertThat(totalOf(page)).isEqualTo(3);
        }

        /**
         * Purpose:
         * Pins that inventory=true keeps a hand-made asset and an IN_SCOPE find and leaves out a NEW and an IGNORED
         * find, before the paging, while inventory=false keeps every asset.
         *
         * Bigger picture:
         * The Inventory tab and the risk and control pickers list through this filter, so they must offer exactly the
         * assets a risk or a control may link, page by page.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("inventory=true lists the hand-made asset and the IN_SCOPE find page by page, never a NEW or IGNORED find")
        void inventoryTrue_pagesThroughTheHandMadeAssetAndTheInScopeFindOnly() throws Exception {
            // Arrange
            // The organization has a hand-made asset (KAST-01) and three Azure finds: IN_SCOPE (KAST-02), NEW (KAST-03)
            // and IGNORED, that is out of scope (KAST-10).
            Tenant tenant = newTenant();
            seed(tenant);
            turnIntoAnAzureFind(tenant, "KAST-02", "IN_SCOPE");
            turnIntoAnAzureFind(tenant, "KAST-03", "NEW");
            turnIntoAnAzureFind(tenant, "KAST-10", "IGNORED");

            // Act
            // A member reads the inventory one asset per page.
            MvcResult firstPage = mockMvc.perform(in(tenant, get(ASSETS + "?inventory=true&page=1&amount=1"),
                    jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn();
            MvcResult secondPage = mockMvc.perform(in(tenant, get(ASSETS + "?inventory=true&page=2&amount=1"),
                    jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn();
            // A member lists with inventory=false.
            List<String> everyAsset = keys(tenant, "?inventory=false");

            // Assert
            // The pages hold the hand-made asset, then the IN_SCOPE find, and both count the two inventory assets.
            assertThat(keysOf(firstPage)).containsExactly("KAST-01");
            assertThat(keysOf(secondPage)).containsExactly("KAST-02");
            assertThat(totalOf(firstPage)).isEqualTo(2);
            assertThat(totalOf(secondPage)).isEqualTo(2);
            // inventory=false adds no filter, so the NEW and IGNORED finds are listed too.
            assertThat(everyAsset).containsExactly("KAST-01", "KAST-02", "KAST-03", "KAST-10");
        }

        /**
         * Purpose:
         * Pins that partOfAssetId lists the parts of that asset only, each carrying its parent.
         *
         * Bigger picture:
         * The asset detail lists its parts through this filter, such as the repositories under one source code
         * asset.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("partOfAssetId lists the finds that are part of that asset, each with the parent's id, key and name")
        void partOfAssetId_listsThePartsOfThatAssetWithTheirParent() throws Exception {
            // Arrange: KAST-02 and KAST-03 are repositories that are part of KAST-01, "AKS cluster".
            Tenant tenant = newTenant();
            seedTwoRepositoriesOfKast01OneMissing(tenant);
            String kast01Id = jdbcTemplate.queryForObject("SELECT id::text FROM kazan.compliance_assets "
                    + "WHERE organization_id = ? AND key = 'KAST-01'", String.class, tenant.organization().getId());

            // Act: a member lists the parts of KAST-01, and of KAST-10, which has none.
            MvcResult partsOfKast01 = mockMvc.perform(in(tenant, get(ASSETS).param("partOfAssetId", kast01Id),
                    jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].partOf.id").value(kast01Id))
                    .andExpect(jsonPath("$.data[0].partOf.key").value("KAST-01"))
                    .andExpect(jsonPath("$.data[0].partOf.name").value("AKS cluster"))
                    .andReturn();
            List<String> partsOfAnAssetWithoutParts = keys(tenant, "?partOfAssetId=" + jdbcTemplate.queryForObject(
                    "SELECT id::text FROM kazan.compliance_assets WHERE organization_id = ? AND key = 'KAST-10'",
                    String.class, tenant.organization().getId()));

            // Assert
            // KAST-01 lists its two repositories, not itself.
            assertThat(keysOf(partsOfKast01)).containsExactly("KAST-02", "KAST-03");
            // KAST-10 has no parts.
            assertThat(partsOfAnAssetWithoutParts).isEmpty();
        }

        /**
         * Purpose:
         * Pins that missing=true lists the find the last complete sync did not see, and missing=false every other
         * asset, the hand-made ones included, with the same flag on each row.
         *
         * Bigger picture:
         * A reviewer works through the missing finds to retire what is gone at the provider.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("missing=true lists the find last seen before the last successful sync of its source; missing=false lists every other asset; each row says whether it is missing")
        void missingFilter_splitsTheFindNotSeenByTheLastSyncFromEveryOtherAsset() throws Exception {
            // Arrange: KAST-03 was last seen the day before the last complete GitHub sync; KAST-02 was seen by it.
            Tenant tenant = newTenant();
            seedTwoRepositoriesOfKast01OneMissing(tenant);

            // Act
            // A member lists the missing finds, then the assets that are not missing.
            List<String> missingAssets = keys(tenant, "?missing=true");
            List<String> presentAssets = keys(tenant, "?missing=false");
            // A member lists every asset.
            MvcResult everyAsset = mockMvc.perform(in(tenant, get(ASSETS), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk()).andReturn();

            // Assert
            // Only KAST-03 is missing.
            assertThat(missingAssets).containsExactly("KAST-03");
            // The hand-made assets and the repository the sync saw are not.
            assertThat(presentAssets).containsExactly("KAST-01", "KAST-02", "KAST-10");
            // The rows carry the same answer as the filter.
            List<Boolean> missingFlags = JsonPath.read(everyAsset.getResponse().getContentAsString(),
                    "$.data[*].missing");
            assertThat(missingFlags).containsExactly(false, false, true, false);
        }

        /**
         * Purpose:
         * Pins the part counts of each row: the parent counts both parts and the missing one, every other asset
         * counts none.
         *
         * Bigger picture:
         * The inventory shows at a glance which asset groups finds and whether any of them disappeared.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("Each row counts the finds that are part of it and how many of them are missing")
        void everyRow_countsItsPartsAndMissingParts() throws Exception {
            // Arrange: KAST-01 has two repositories as parts, one of them missing.
            Tenant tenant = newTenant();
            seedTwoRepositoriesOfKast01OneMissing(tenant);

            // Act: a member lists every asset.
            MvcResult everyAsset = mockMvc.perform(in(tenant, get(ASSETS), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk()).andReturn();

            // Assert
            // KAST-01 counts two parts and one missing; KAST-02, KAST-03 and KAST-10 count none.
            String body = everyAsset.getResponse().getContentAsString();
            List<Integer> partCounts = JsonPath.read(body, "$.data[*].partCount");
            List<Integer> missingPartCounts = JsonPath.read(body, "$.data[*].missingPartCount");
            assertThat(partCounts).containsExactly(2, 0, 0, 0);
            assertThat(missingPartCounts).containsExactly(1, 0, 0, 0);
        }

        /**
         * Purpose:
         * Pins that externalId finds a find with case ignored and that the search also matches the provider id.
         *
         * Bigger picture:
         * A reviewer pastes an id from the provider's console, in whatever case it shows.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-08
         * @updated 2026-12-08
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("externalId finds the find exactly with case ignored, and search matches part of the external id")
        void externalIdAndSearch_findTheFindByItsProviderId() throws Exception {
            // Arrange: KAST-02 and KAST-03 are repositories with the external ids repo-kast-02 and repo-kast-03.
            Tenant tenant = newTenant();
            seedTwoRepositoriesOfKast01OneMissing(tenant);

            // Act: a member filters by an external id in upper case and by part of one, and searches for one.
            List<String> exactInUpperCase = keys(tenant, "?externalId=REPO-KAST-02");
            List<String> partialExternalId = keys(tenant, "?externalId=repo-kast-0");
            List<String> searchByExternalId = searchKeys(tenant, "REPO-KAST-03");

            // Assert
            // The exact id finds its one find, case ignored.
            assertThat(exactInUpperCase).containsExactly("KAST-02");
            // Part of an id is no external id.
            assertThat(partialExternalId).isEmpty();
            // The search finds KAST-03 by its external id, which no key or name holds.
            assertThat(searchByExternalId).containsExactly("KAST-03");
        }

        /**
         * Purpose:
         * Pins that a page past the end answers an empty page that still counts every asset.
         *
         * Bigger picture:
         * A page link kept after assets were deleted must not fail the screen.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("A page past the end is empty and still counts every asset")
        void pagePastTheEnd_isEmptyAndCountsEveryAsset() throws Exception {
            // Arrange
            // The organization has the four seeded assets.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act: a member reads the fifth page of two.
            MvcResult page = mockMvc.perform(in(tenant, get(ASSETS + "?page=5&amount=2"),
                    jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn();

            // Assert: the page holds no asset, and the total still counts four.
            assertThat(keysOf(page)).isEmpty();
            assertThat(totalOf(page)).isEqualTo(4);
        }

        /**
         * Purpose:
         * Pins that a page below 1 and an amount outside 1 to 50 are refused with 422 GEN_VAL_001.
         *
         * Bigger picture:
         * The amount limit keeps one request from reading the whole inventory with its links, as on every paged
         * Kazan list.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         * @param query the out-of-range query string
         * @throws Exception if the request cannot be performed
         */
        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"?page=0", "?amount=0", "?amount=51"})
        @DisplayName("A page below 1 or an amount outside 1 to 50 is refused with 422 GEN_VAL_001")
        void pagingOutOfRange_isRefused(String query) throws Exception {
            // Arrange
            // The organization exists; no asset is needed to be refused.
            Tenant tenant = newTenant();

            // Act and Assert: the member's request is refused as invalid.
            mockMvc.perform(in(tenant, get(ASSETS + query), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }

        /**
         * Purpose:
         * Pins that ownerId keeps the assets that member owns, alone and combined with another filter, and that an
         * unknown member owns nothing.
         *
         * Bigger picture:
         * ISO/IEC 27001 makes each asset owner accountable for its protection, so an owner must be able to list
         * exactly the assets they answer for.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("ownerId keeps the assets that member owns, alone and combined with status; an unknown member owns none")
        void ownerIdFilter_keepsTheAssetsOfThatMember() throws Exception {
            // Arrange: the OWNER owns KAST-01 and the retired KAST-03, the ADMIN owns KAST-02, KAST-10 has no owner.
            Tenant tenant = newTenant();
            seedTwoOwnersAndAnUnownedFind(tenant);

            // Act: a member filters the inventory by owner.
            List<String> assetsOfTheOwner = keys(tenant, "?ownerId=" + tenant.owner().getUser().getId());
            List<String> assetsOfTheAdmin = keys(tenant, "?ownerId=" + tenant.admin().getUser().getId());
            List<String> activeAssetsOfTheOwner = keys(tenant,
                    "?ownerId=" + tenant.owner().getUser().getId() + "&status=ACTIVE");
            List<String> assetsOfAnUnknownMember = keys(tenant, "?ownerId=" + UUID.randomUUID());

            // Assert
            // Each owner sees only their own assets; the unowned find matches no owner.
            assertThat(assetsOfTheOwner).containsExactly("KAST-01", "KAST-03");
            assertThat(assetsOfTheAdmin).containsExactly("KAST-02");
            // The owner filter combines with the status filter.
            assertThat(activeAssetsOfTheOwner).containsExactly("KAST-01");
            // A member who owns nothing gets an empty list.
            assertThat(assetsOfAnUnknownMember).isEmpty();
        }

        /**
         * Purpose:
         * Pins that every row and the detail name the owner with the names and positions of the owner's membership,
         * and that a find without an owner shows no owner and an empty list of positions.
         *
         * Bigger picture:
         * The register shows who is accountable for each asset, so it names a person and a position rather than an
         * id, and a find not yet in scope must read as unowned rather than break the list.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-16
         * @updated 2026-12-16
         * @throws Exception if the request cannot be performed
         */
        @Test
        @DisplayName("Every row and the detail name the owner with the positions of the owner's membership; a find without an owner shows none")
        void everyRowAndTheDetail_nameTheOwnerAndPositions() throws Exception {
            // Arrange: Ada, the CISO, owns KAST-01; the ADMIN owns KAST-02 and holds no position; KAST-10 has no owner.
            Tenant tenant = newTenant();
            seedTwoOwnersAndAnUnownedFind(tenant);
            String ada = tenant.owner().getUser().getId().toString();
            String admin = tenant.admin().getUser().getId().toString();
            String kast01Id = jdbcTemplate.queryForObject("SELECT id::text FROM kazan.compliance_assets "
                    + "WHERE organization_id = ? AND key = 'KAST-01'", String.class, tenant.organization().getId());

            // Act and Assert
            // The list names each row's owner and positions; KAST-10, the fourth row, has neither.
            mockMvc.perform(in(tenant, get(ASSETS), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].owner.id").value(ada))
                    .andExpect(jsonPath("$.data[0].owner.firstName").value("Ada"))
                    .andExpect(jsonPath("$.data[0].owner.lastName").value("Lovelace"))
                    .andExpect(jsonPath("$.data[0].ownerPositions.length()").value(1))
                    .andExpect(jsonPath("$.data[0].ownerPositions[0]").value("CISO"))
                    .andExpect(jsonPath("$.data[1].owner.id").value(admin))
                    .andExpect(jsonPath("$.data[1].ownerPositions").isEmpty())
                    .andExpect(jsonPath("$.data[3].key").value("KAST-10"))
                    .andExpect(jsonPath("$.data[3].owner").doesNotExist())
                    .andExpect(jsonPath("$.data[3].ownerPositions").isArray())
                    .andExpect(jsonPath("$.data[3].ownerPositions").isEmpty())
                    .andExpect(jsonPath("$.data[0].ownerId").doesNotExist());
            // The detail of KAST-01 names the same owner and position.
            mockMvc.perform(in(tenant, get(ASSETS + "/" + kast01Id), jwtOf(tenant.member().getUser()), null))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.owner.id").value(ada))
                    .andExpect(jsonPath("$.data.owner.firstName").value("Ada"))
                    .andExpect(jsonPath("$.data.ownerPositions[0]").value("CISO"));
        }
    }

    /**
     * Purpose:
     * Reads the total number of matching assets from the pagination block of a list response.
     *
     * Bigger picture:
     * The screen offers the other pages from this total, so the paging tests compare it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param result the list response
     * @return the total number of matching assets
     * @throws Exception if the body cannot be read
     */
    private static int totalOf(MvcResult result) throws Exception {
        Number total = JsonPath.read(result.getResponse().getContentAsString(), "$.pagination.totalElements");
        return total.intValue();
    }
}
