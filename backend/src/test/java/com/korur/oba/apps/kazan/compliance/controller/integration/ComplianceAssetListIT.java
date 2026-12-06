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
 * The asset list against the migrated database: a member reads every asset of the
 * organization by number; the key filter is exact and case ignored (KAST-1 never finds
 * KAST-10); the search is partial over key and name and takes the LIKE wildcards
 * literally; the category and status filters narrow alone and combined; sortBy=name
 * sorts, and an unknown sortBy falls back to the default order.
 */
class ComplianceAssetListIT extends AbstractComplianceRegisterIT {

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

    private List<String> keys(Tenant tenant, String query) throws Exception {
        return keysOf(mockMvc.perform(in(tenant, get(ASSETS + query), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andReturn());
    }

    /** Sends the search as a request parameter, so a % reaches the server unencoded. */
    private List<String> searchKeys(Tenant tenant, String search) throws Exception {
        return keysOf(mockMvc.perform(in(tenant, get(ASSETS).param("search", search),
                jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn());
    }

    private static List<String> keysOf(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.data[*].key");
    }

    /**
     * Assets KAST-01 "AKS cluster" (INFRASTRUCTURE, ACTIVE), KAST-02 "100% uptime monitor"
     * (SOFTWARE, ACTIVE), KAST-03 "Backup_vault" (INFRASTRUCTURE, RETIRED) and KAST-10
     * "Laptop" (HARDWARE, ACTIVE), so an exact key differs from a partial one.
     */
    private void seed(Tenant tenant) throws Exception {
        createdId(postAsAdmin(tenant, ASSETS, body("AKS cluster", "INFRASTRUCTURE", "ACTIVE")));
        createdId(postAsAdmin(tenant, ASSETS, body("100% uptime monitor", "SOFTWARE", "ACTIVE")));
        createdId(postAsAdmin(tenant, ASSETS, body("Backup_vault", "INFRASTRUCTURE", "RETIRED")));
        jdbcTemplate.update("UPDATE kazan.compliance_settings SET asset_key_counter = 9 WHERE organization_id = ?",
                tenant.organization().getId());
        createdId(postAsAdmin(tenant, ASSETS, body("Laptop", "HARDWARE", "ACTIVE")));
    }

    @Test
    void listAssets_noFilter_answersEveryAssetToAMemberByNumber() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "")).containsExactly("KAST-01", "KAST-02", "KAST-03", "KAST-10");
    }

    @Test
    void listAssets_keyFilter_isExactAndCaseIgnored() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "?key=kast-10")).containsExactly("KAST-10");
        assertThat(keys(tenant, "?key=KAST-1")).isEmpty();
        assertThat(keys(tenant, "?key=KAST-99")).isEmpty();
    }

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

    @Test
    void listAssets_categoryAndStatusFilters_narrowAloneAndCombined() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "?category=INFRASTRUCTURE")).containsExactly("KAST-01", "KAST-03");
        assertThat(keys(tenant, "?status=RETIRED")).containsExactly("KAST-03");
        assertThat(keys(tenant, "?category=INFRASTRUCTURE&status=ACTIVE")).containsExactly("KAST-01");
        assertThat(keys(tenant, "?category=ACCOUNT")).isEmpty();
    }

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
