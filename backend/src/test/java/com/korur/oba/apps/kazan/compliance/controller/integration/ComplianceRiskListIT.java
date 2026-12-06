package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

/**
 * The risk list against the migrated database: a member reads every live risk of the
 * organization by score descending then number; the key filter is exact and case
 * ignored (KRSK-1 never finds KRSK-10); the search is partial over key and title and
 * takes the LIKE wildcards literally; each filter narrows alone and in combination;
 * sortBy=title sorts, an unknown sortBy falls back to the default order; and a deleted
 * risk is never listed. A vulnerability link to a missing, foreign or deleted
 * vulnerability answers 422 KAZ_VAL_071.
 */
class ComplianceRiskListIT extends AbstractComplianceRegisterIT {

    private static final String REQUIREMENTS = "/kazan/compliance/requirements";
    private static final String VULNERABILITIES = "/kazan/vulnerabilities";

    /** The seeded register: its two assets and the linked requirement and vulnerability. */
    private record Register(String firstAsset, String secondAsset, String requirement, String vulnerability) {
    }

    private static String body(String title, String ownerRole, int likelihood, int impact, String treatment,
                               String status, boolean approved, String assetId) {
        String approval = "\"approval\":\"DRAFT\"";
        if (approved) {
            approval = "\"approval\":\"APPROVED\",\"approvedOn\":\"2026-11-18\",\"approvedBy\":\"CISO and CEO\"";
        }
        return """
                {"title":"%s","ownerRole":"%s","likelihood":%d,"impact":%d,"treatment":"%s","status":"%s",%s,
                 "assetIds":["%s"]}""".formatted(title, ownerRole, likelihood, impact, treatment, status, approval,
                assetId);
    }

    private String create(Tenant tenant, String body) throws Exception {
        return createdId(postAsAdmin(tenant, RISKS, body));
    }

    private String requirementId(Tenant tenant, String code) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, get(REQUIREMENTS + "?key=ISO27001:2022/" + code),
                jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn();
        return read(result, "$.data[0].id");
    }

    private String createVulnerability(Tenant tenant, String title) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, post(VULNERABILITIES), jwtOf(tenant.member().getUser()),
                        "{\"title\":\"%s\",\"description\":\"details\",\"impactScore\":9.1}".formatted(title)))
                .andExpect(status().isCreated()).andReturn();
        return read(result, "$.data.id");
    }

    private List<String> keys(Tenant tenant, String query) throws Exception {
        return keysOf(mockMvc.perform(in(tenant, get(RISKS + query), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andReturn());
    }

    /** Sends the search as a request parameter, so a % reaches the server unencoded. */
    private List<String> searchKeys(Tenant tenant, String search) throws Exception {
        return keysOf(mockMvc.perform(in(tenant, get(RISKS).param("search", search),
                jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn());
    }

    private static List<String> keysOf(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.data[*].key");
    }

    /**
     * Risks KRSK-01 to KRSK-04 and KRSK-10, so an exact key differs from a partial one:
     * KRSK-01 "Data leak" (CISO, 16, REDUCTION, OPEN, first asset), KRSK-02 "100% outage"
     * (CTO, 10, TRANSFER, IN_TREATMENT, APPROVED, second asset), KRSK-03 "Backup_restore gap"
     * (CISO, 16, AVOIDANCE, CONTROLLED, first asset, requirement A.5.9), KRSK-04 "Phishing"
     * (Lead Engineer, 1, REDUCTION, OPEN, second asset, one vulnerability) and KRSK-10
     * "Malware" (Lead Engineer, 6, REDUCTION, IN_TREATMENT, second asset). All but KRSK-02
     * are drafts.
     */
    private Register seed(Tenant tenant) throws Exception {
        String firstAsset = createAsset(tenant, "AKS");
        String secondAsset = createAsset(tenant, "Laptop");
        create(tenant, body("Data leak", "CISO", 4, 4, "REDUCTION", "OPEN", false, firstAsset));
        create(tenant, body("100% outage", "CTO", 2, 5, "TRANSFER", "IN_TREATMENT", true, secondAsset));
        String third = create(tenant, body("Backup_restore gap", "CISO", 4, 4, "AVOIDANCE", "CONTROLLED", false,
                firstAsset));
        String fourth = create(tenant, body("Phishing", "Lead Engineer", 1, 1, "REDUCTION", "OPEN", false,
                secondAsset));
        jdbcTemplate.update("UPDATE kazan.compliance_settings SET risk_key_counter = 9 WHERE organization_id = ?",
                tenant.organization().getId());
        create(tenant, body("Malware", "Lead Engineer", 3, 2, "REDUCTION", "IN_TREATMENT", false, secondAsset));

        String requirement = requirementId(tenant, "A.5.9");
        mockMvc.perform(in(tenant, put(RISKS + "/" + third + "/requirements"), jwtOf(tenant.admin().getUser()),
                        "{\"frameworkKey\":\"ISO27001:2022\",\"requirementIds\":" + idArray(requirement) + "}"))
                .andExpect(status().isOk());
        String vulnerability = createVulnerability(tenant, "Open port");
        mockMvc.perform(in(tenant, put(RISKS + "/" + fourth + "/vulnerabilities"), jwtOf(tenant.admin().getUser()),
                        "{\"vulnerabilityIds\":" + idArray(vulnerability) + "}"))
                .andExpect(status().isOk());
        return new Register(firstAsset, secondAsset, requirement, vulnerability);
    }

    @Test
    void listRisks_noFilter_answersEveryRiskToAMemberByScoreDescendingThenNumber() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        mockMvc.perform(in(tenant, get(RISKS), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(5))
                .andExpect(jsonPath("$.data[0].key").value("KRSK-01"))
                .andExpect(jsonPath("$.data[0].score").value(16))
                .andExpect(jsonPath("$.data[0].level").value("CRITICAL"));
        assertThat(keys(tenant, "")).containsExactly("KRSK-01", "KRSK-03", "KRSK-02", "KRSK-10", "KRSK-04");
    }

    @Test
    void listRisks_keyFilter_isExactAndCaseIgnored() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "?key=krsk-01")).containsExactly("KRSK-01");
        assertThat(keys(tenant, "?key=KRSK-10")).containsExactly("KRSK-10");
        assertThat(keys(tenant, "?key=KRSK-1")).isEmpty();
        assertThat(keys(tenant, "?key=KRSK-99")).isEmpty();
    }

    @Test
    void listRisks_search_matchesKeyOrTitlePartiallyAndTakesWildcardsLiterally() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(searchKeys(tenant, " LEAK ")).containsExactly("KRSK-01");
        assertThat(searchKeys(tenant, "krsk-1")).containsExactly("KRSK-10");
        assertThat(searchKeys(tenant, "%")).containsExactly("KRSK-02");
        assertThat(searchKeys(tenant, "_")).containsExactly("KRSK-03");
        assertThat(searchKeys(tenant, "nothing")).isEmpty();
    }

    @Test
    void listRisks_eachFilterAlone_keepsOnlyTheMatchingRisks() throws Exception {
        Tenant tenant = newTenant();
        Register register = seed(tenant);

        assertThat(keys(tenant, "?status=OPEN")).containsExactly("KRSK-01", "KRSK-04");
        assertThat(keys(tenant, "?treatment=AVOIDANCE")).containsExactly("KRSK-03");
        assertThat(keys(tenant, "?approval=APPROVED")).containsExactly("KRSK-02");
        assertThat(keys(tenant, "?ownerRole=ciso")).containsExactly("KRSK-01", "KRSK-03");
        assertThat(keys(tenant, "?ownerRole=CIS")).isEmpty();
        assertThat(keys(tenant, "?assetId=" + register.firstAsset())).containsExactly("KRSK-01", "KRSK-03");
        assertThat(keys(tenant, "?requirementId=" + register.requirement())).containsExactly("KRSK-03");
        assertThat(keys(tenant, "?vulnerabilityId=" + register.vulnerability())).containsExactly("KRSK-04");
        assertThat(keys(tenant, "?assetId=" + UUID.randomUUID())).isEmpty();
    }

    @Test
    void listRisks_combinedFilters_keepTheRisksMatchingAll() throws Exception {
        Tenant tenant = newTenant();
        Register register = seed(tenant);

        assertThat(keys(tenant, "?status=OPEN&assetId=" + register.firstAsset())).containsExactly("KRSK-01");
        assertThat(keys(tenant, "?ownerRole=CISO&treatment=AVOIDANCE")).containsExactly("KRSK-03");
        assertThat(keys(tenant, "?status=IN_TREATMENT&approval=DRAFT&assetId=" + register.secondAsset()))
                .containsExactly("KRSK-10");
        assertThat(keys(tenant, "?approval=APPROVED&search=leak")).isEmpty();
    }

    @Test
    void listRisks_sortByTitle_sortsByTitleAndAnUnknownSortByFallsBackToTheDefault() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "?sortBy=title")).containsExactly("KRSK-02", "KRSK-03", "KRSK-01", "KRSK-10",
                "KRSK-04");
        assertThat(keys(tenant, "?sortBy=title&sortDirection=desc")).containsExactly("KRSK-04", "KRSK-10",
                "KRSK-01", "KRSK-03", "KRSK-02");
        assertThat(keys(tenant, "?sortBy=key&sortDirection=desc")).containsExactly("KRSK-10", "KRSK-04",
                "KRSK-03", "KRSK-02", "KRSK-01");
        assertThat(keys(tenant, "?sortBy=nope")).containsExactly("KRSK-01", "KRSK-03", "KRSK-02", "KRSK-10",
                "KRSK-04");
    }

    @Test
    void listRisks_deletedRisk_isLeftOutOfEveryList() throws Exception {
        Tenant tenant = newTenant();
        Register register = seed(tenant);
        String first = read(mockMvc.perform(in(tenant, get(RISKS + "?key=KRSK-01"),
                jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn(), "$.data[0].id");

        mockMvc.perform(in(tenant, delete(RISKS + "/" + first), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        assertThat(keys(tenant, "")).containsExactly("KRSK-03", "KRSK-02", "KRSK-10", "KRSK-04");
        assertThat(keys(tenant, "?key=KRSK-01")).isEmpty();
        assertThat(searchKeys(tenant, "leak")).isEmpty();
        assertThat(keys(tenant, "?assetId=" + register.firstAsset())).containsExactly("KRSK-03");
    }

    @Test
    void setRiskVulnerabilities_unknownForeignOrDeletedVulnerability_answers422NamingItAndKeepsTheLinks()
            throws Exception {
        Tenant tenant = newTenant();
        Tenant other = newTenant();
        String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
        String linked = createVulnerability(tenant, "Open port");
        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/vulnerabilities"), jwtOf(tenant.admin().getUser()),
                "{\"vulnerabilityIds\":" + idArray(linked) + "}")).andExpect(status().isOk());
        String foreign = createVulnerability(other, "Foreign port");
        String deleted = createVulnerability(tenant, "Closed port");
        mockMvc.perform(in(tenant, delete(VULNERABILITIES + "/" + deleted), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());
        String unknown = UUID.randomUUID().toString();

        for (String missing : List.of(foreign, deleted, unknown)) {
            mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/vulnerabilities"),
                            jwtOf(tenant.admin().getUser()), "{\"vulnerabilityIds\":" + idArray(linked, missing) + "}"))
                    .andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_071"))
                    .andExpect(jsonPath("$.error.errorValues.vulnerabilityIds.length()").value(1))
                    .andExpect(jsonPath("$.error.errorValues.vulnerabilityIds[0]").value(missing));
        }

        mockMvc.perform(in(tenant, get(RISKS + "?vulnerabilityId=" + linked), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].vulnerabilities.length()").value(1))
                .andExpect(jsonPath("$.data[0].vulnerabilities[0].id").value(linked));
    }
}
