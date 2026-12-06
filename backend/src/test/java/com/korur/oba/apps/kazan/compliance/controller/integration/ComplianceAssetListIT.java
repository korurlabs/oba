package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;

/**
 * Purpose:
 * Pins the asset list against the migrated database: a member reads every asset of the organization by number;
 * the key filter is exact and case ignored (KAST-1 never finds KAST-10); the search is partial over key and name and
 * takes the LIKE wildcards literally; the category and status filters narrow alone and combined; sortBy=name sorts,
 * and an unknown sortBy falls back to the default order.
 *
 * Bigger picture:
 * The asset inventory is where an organization finds the scope of its ISMS, so a key cited in an audit must find
 * exactly one asset and a typed search must never turn into a pattern.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceAssetListIT extends AbstractComplianceRegisterIT {

    /**
     * Purpose:
     * Builds an asset request with the given name, category and status; a RETIRED asset gets a reason.
     *
     * Bigger picture:
     * The list tests seed assets that differ only in the fields they filter, sort and search on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param name the asset name
     * @param category the asset category
     * @param status the asset status
     * @return the JSON body
     */
    private static String body(String name, String category, String status) {
        String reason = "null";
        if ("RETIRED".equals(status)) {
            reason = "\"Replaced\"";
        }
        return """
                {"name":"%s","category":"%s","ownerRole":"Lead Engineer","location":"Azure",
                 "confidentiality":"HIGH","integrity":"HIGH","availability":"LOW","status":"%s",
                 "retirementReason":%s}""".formatted(name, category, status, reason);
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
        createdId(postAsAdmin(tenant, ASSETS, body("AKS cluster", "INFRASTRUCTURE", "ACTIVE")));
        createdId(postAsAdmin(tenant, ASSETS, body("100% uptime monitor", "SOFTWARE", "ACTIVE")));
        createdId(postAsAdmin(tenant, ASSETS, body("Backup_vault", "INFRASTRUCTURE", "RETIRED")));
        jdbcTemplate.update("UPDATE kazan.compliance_settings SET asset_key_counter = 9 WHERE organization_id = ?",
                tenant.organization().getId());
        createdId(postAsAdmin(tenant, ASSETS, body("Laptop", "HARDWARE", "ACTIVE")));
    }

    /**
     * Purpose:
     * Pins that a member reads all four assets, ordered by number.
     *
     * Bigger picture:
     * The default order follows the keys, so the inventory reads the way it was built.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void listAssets_noFilter_answersEveryAssetToAMemberByNumber() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "")).containsExactly("KAST-01", "KAST-02", "KAST-03", "KAST-10");
    }

    /**
     * Purpose:
     * Pins that key kast-10 finds KAST-10 only, while KAST-1 and an unknown key find nothing.
     *
     * Bigger picture:
     * A key lookup resolves one cited asset, so it must never match a longer key that starts the same way.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void listAssets_keyFilter_isExactAndCaseIgnored() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "?key=kast-10")).containsExactly("KAST-10");
        assertThat(keys(tenant, "?key=KAST-1")).isEmpty();
        assertThat(keys(tenant, "?key=KAST-99")).isEmpty();
    }

    /**
     * Purpose:
     * Pins that the search is trimmed, case ignored and partial over key and name, and that % and _ match
     * only names that hold them.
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
    void listAssets_search_matchesKeyOrNamePartiallyAndTakesWildcardsLiterally() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(searchKeys(tenant, " CLUSTER ")).containsExactly("KAST-01");
        assertThat(searchKeys(tenant, "kast-1")).containsExactly("KAST-10");
        assertThat(searchKeys(tenant, "%")).containsExactly("KAST-02");
        assertThat(searchKeys(tenant, "_")).containsExactly("KAST-03");
        assertThat(searchKeys(tenant, "nothing")).isEmpty();
    }

    /**
     * Purpose:
     * Pins that the category and status filters narrow the list alone and together, and that a category
     * without assets answers an empty list.
     *
     * Bigger picture:
     * The inventory is reviewed by category and by whether an asset is still in scope.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void listAssets_categoryAndStatusFilters_narrowAloneAndCombined() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "?category=INFRASTRUCTURE")).containsExactly("KAST-01", "KAST-03");
        assertThat(keys(tenant, "?status=RETIRED")).containsExactly("KAST-03");
        assertThat(keys(tenant, "?category=INFRASTRUCTURE&status=ACTIVE")).containsExactly("KAST-01");
        assertThat(keys(tenant, "?category=ACCOUNT")).isEmpty();
    }

    /**
     * Purpose:
     * Pins sortBy=name in both directions, sortBy=key descending by number, and that an unknown sortBy
     * answers the default order.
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
    void listAssets_sortByName_sortsByNameAndAnUnknownSortByFallsBackToTheDefault() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "?sortBy=name")).containsExactly("KAST-02", "KAST-01", "KAST-03", "KAST-10");
        assertThat(keys(tenant, "?sortBy=name&sortDirection=desc"))
                .containsExactly("KAST-10", "KAST-03", "KAST-01", "KAST-02");
        assertThat(keys(tenant, "?sortBy=key&sortDirection=desc"))
                .containsExactly("KAST-10", "KAST-03", "KAST-02", "KAST-01");
        assertThat(keys(tenant, "?sortBy=nope")).containsExactly("KAST-01", "KAST-02", "KAST-03", "KAST-10");
    }
}
