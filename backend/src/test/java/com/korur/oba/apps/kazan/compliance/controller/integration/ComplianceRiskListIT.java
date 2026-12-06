package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

/**
 * Purpose:
 * Pins the risk list against the migrated database: a member reads every live risk of the organization by score
 * descending then number; the key filter is exact and case ignored (KRSK-1 never finds KRSK-10); the search is
 * partial over key and title and takes the LIKE wildcards literally; each filter narrows alone and in combination;
 * sortBy=title sorts, an unknown sortBy falls back to the default order; and a deleted risk is never listed. A
 * vulnerability link to a missing, foreign or deleted vulnerability answers 422 KAZ_VAL_071.
 *
 * Bigger picture:
 * Risk owners work the ISO/IEC 27001 risk register from the highest score down, so the default order puts the
 * worst risks first, and a key cited in an audit must find exactly one risk.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceRiskListIT extends AbstractComplianceRegisterIT {

    // Endpoint of the framework requirements, seeded with ISO/IEC 27001:2022.
    private static final String REQUIREMENTS = "/kazan/compliance/requirements";

    // Endpoint of the vulnerability register.
    private static final String VULNERABILITIES = "/kazan/vulnerabilities";

    /**
     * Purpose:
     * Holds the seeded register: its two assets and the linked requirement and vulnerability.
     *
     * Bigger picture:
     * The filter tests query by these IDs, so the seed hands them back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param firstAsset ID of the asset of KRSK-01 and KRSK-03
     * @param secondAsset ID of the asset of the other risks
     * @param requirement ID of requirement A.5.9, linked to KRSK-03
     * @param vulnerability ID of the vulnerability linked to KRSK-04
     */
    private record Register(String firstAsset, String secondAsset, String requirement, String vulnerability) {
    }

    /**
     * Purpose:
     * Builds a risk request on one asset with the given owner, scores, treatment and status, approved or draft.
     *
     * Bigger picture:
     * The list tests seed risks that differ in the fields they filter, sort and search on; an approved risk
     * carries its approval date and approvers.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param title the risk title
     * @param ownerRole the owner role
     * @param likelihood the likelihood, 1 to 5
     * @param impact the impact, 1 to 5
     * @param treatment the treatment
     * @param status the status
     * @param approved whether the risk is approved
     * @param assetId ID of the asset
     * @return the JSON body
     */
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

    /**
     * Purpose:
     * Turns a risk create body into an update body: the same fields and assets, the given requirement and
     * vulnerability lists, and the version the edit is based on.
     *
     * Bigger picture:
     * Requirements and vulnerabilities are linked through the risk update, which carries every field, so the seeded
     * score, owner and status must be sent unchanged for the filters to see them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param createBody the body the risk was created with
     * @param requirementIds the JSON array of requirement IDs
     * @param vulnerabilityIds the JSON array of vulnerability IDs
     * @param version the risk version the edit is based on
     * @return the JSON body
     */
    private static String withLinks(String createBody, String requirementIds, String vulnerabilityIds, long version) {
        int end = createBody.lastIndexOf('}');
        return createBody.substring(0, end) + ",\"requirementIds\":" + requirementIds + ",\"vulnerabilityIds\":"
                + vulnerabilityIds + ",\"version\":" + version + "}";
    }

    /**
     * Purpose:
     * Creates a risk from the given body as the admin.
     *
     * Bigger picture:
     * The seed builds bodies with more fields than the shared risk body sets.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @param body the JSON body
     * @return the risk ID
     * @throws Exception if the request cannot be performed
     */
    private String create(Tenant tenant, String body) throws Exception {
        return createdId(postAsAdmin(tenant, RISKS, body));
    }

    /**
     * Purpose:
     * Looks up the ID of an ISO/IEC 27001:2022 requirement by its code through the requirement list.
     *
     * Bigger picture:
     * Requirements are seeded by the migrations, so the tests resolve their IDs instead of inserting them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @param code the requirement code, such as A.5.9
     * @return the requirement ID
     * @throws Exception if the request cannot be performed
     */
    private String requirementId(Tenant tenant, String code) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, get(REQUIREMENTS + "?key=ISO27001:2022/" + code),
                jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn();
        return read(result, "$.data[0].id");
    }

    /**
     * Purpose:
     * Creates a vulnerability with impact score 9.1 through the API as the member.
     *
     * Bigger picture:
     * The vulnerability filter and the link checks need real vulnerabilities of an organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @param title the vulnerability title
     * @return the vulnerability ID
     * @throws Exception if the request cannot be performed
     */
    private String createVulnerability(Tenant tenant, String title) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, post(VULNERABILITIES), jwtOf(tenant.member().getUser()),
                        "{\"title\":\"%s\",\"description\":\"details\",\"impactScore\":9.1}".formatted(title)))
                .andExpect(status().isCreated()).andReturn();
        return read(result, "$.data.id");
    }

    /**
     * Purpose:
     * Lists the risks as the member with the given query string and reads their keys in order.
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
        return keysOf(mockMvc.perform(in(tenant, get(RISKS + query), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andReturn());
    }

    /**
     * Purpose:
     * Lists the risks as the member with the search as a request parameter and reads their keys in order.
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
        return keysOf(mockMvc.perform(in(tenant, get(RISKS).param("search", search),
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
     * Seeds KRSK-01 "Data leak" (CISO, 16, REDUCTION, OPEN, first asset), KRSK-02 "100% outage" (CTO, 10,
     * TRANSFER, IN_TREATMENT, APPROVED, second asset), KRSK-03 "Backup_restore gap" (CISO, 16, AVOIDANCE, CONTROLLED,
     * first asset, requirement A.5.9), KRSK-04 "Phishing" (Lead Engineer, 1, REDUCTION, OPEN, second asset, one
     * vulnerability) and KRSK-10 "Malware" (Lead Engineer, 6, REDUCTION, IN_TREATMENT, second asset). All but KRSK-02
     * are drafts.
     *
     * Bigger picture:
     * The counter is moved to 9 before the last risk, so an exact key differs from a partial one; two risks share
     * score 16, so the tie-break on the number shows; the titles hold the LIKE wildcards % and _.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @return the IDs of the seeded assets, requirement and vulnerability
     * @throws Exception if the request cannot be performed
     */
    private Register seed(Tenant tenant) throws Exception {
        String firstAsset = createAsset(tenant, "AKS");
        String secondAsset = createAsset(tenant, "Laptop");
        create(tenant, body("Data leak", "CISO", 4, 4, "REDUCTION", "OPEN", false, firstAsset));
        create(tenant, body("100% outage", "CTO", 2, 5, "TRANSFER", "IN_TREATMENT", true, secondAsset));
        String thirdBody = body("Backup_restore gap", "CISO", 4, 4, "AVOIDANCE", "CONTROLLED", false, firstAsset);
        String third = create(tenant, thirdBody);
        String fourthBody = body("Phishing", "Lead Engineer", 1, 1, "REDUCTION", "OPEN", false, secondAsset);
        String fourth = create(tenant, fourthBody);
        jdbcTemplate.update("UPDATE kazan.compliance_settings SET risk_key_counter = 9 WHERE organization_id = ?",
                tenant.organization().getId());
        create(tenant, body("Malware", "Lead Engineer", 3, 2, "REDUCTION", "IN_TREATMENT", false, secondAsset));

        String requirement = requirementId(tenant, "A.5.9");
        putAsAdmin(tenant, RISKS + "/" + third, withLinks(thirdBody, idArray(requirement), "[]", 0))
                .andExpect(status().isOk());
        String vulnerability = createVulnerability(tenant, "Open port");
        putAsAdmin(tenant, RISKS + "/" + fourth, withLinks(fourthBody, "[]", idArray(vulnerability), 0))
                .andExpect(status().isOk());
        return new Register(firstAsset, secondAsset, requirement, vulnerability);
    }

    /**
     * Purpose:
     * Pins that a member reads all five risks by score descending then number, the first with score 16 and
     * level CRITICAL.
     *
     * Bigger picture:
     * The worst risks need attention first, and the tie-break keeps risks of equal score in key order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that krsk-01 and KRSK-10 each find their one risk, while KRSK-1 and an unknown key find nothing.
     *
     * Bigger picture:
     * A key lookup resolves one cited risk, so it must never match a longer key that starts the same way.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void listRisks_keyFilter_isExactAndCaseIgnored() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(keys(tenant, "?key=krsk-01")).containsExactly("KRSK-01");
        assertThat(keys(tenant, "?key=KRSK-10")).containsExactly("KRSK-10");
        assertThat(keys(tenant, "?key=KRSK-1")).isEmpty();
        assertThat(keys(tenant, "?key=KRSK-99")).isEmpty();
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
    void listRisks_search_matchesKeyOrTitlePartiallyAndTakesWildcardsLiterally() throws Exception {
        Tenant tenant = newTenant();
        seed(tenant);

        assertThat(searchKeys(tenant, " LEAK ")).containsExactly("KRSK-01");
        assertThat(searchKeys(tenant, "krsk-1")).containsExactly("KRSK-10");
        assertThat(searchKeys(tenant, "%")).containsExactly("KRSK-02");
        assertThat(searchKeys(tenant, "_")).containsExactly("KRSK-03");
        assertThat(searchKeys(tenant, "nothing")).isEmpty();
    }

    /**
     * Purpose:
     * Pins each filter alone: status, treatment, approval, owner role (exact, case ignored), asset, requirement
     * and vulnerability, and that an unknown asset finds nothing.
     *
     * Bigger picture:
     * Risk owners review the register by owner, by treatment state and by what the risk is linked to.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that combined filters, and a filter with the search, keep only the risks that match all of them.
     *
     * Bigger picture:
     * Filters narrow together, so a review can ask for, say, the open risks on one asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins sortBy=title in both directions, sortBy=key descending by number, and that an unknown sortBy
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

    /**
     * Purpose:
     * Pins that a deleted risk is left out of the plain list, the key filter, the search and the asset filter.
     *
     * Bigger picture:
     * A soft-deleted risk stays in the database for the audit trail but is no longer part of the register.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that a risk update naming a vulnerability of another organization, a deleted one or an unknown ID
     * answers 422 KAZ_VAL_071 naming only that ID, and that the existing link stays.
     *
     * Bigger picture:
     * A risk may only name live vulnerabilities of its own organization, and a refused update must change nothing.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void updateRisk_unknownForeignOrDeletedVulnerability_answers422NamingItAndKeepsTheLinks()
            throws Exception {
        Tenant tenant = newTenant();
        Tenant other = newTenant();
        String asset = createAsset(tenant, "AKS");
        String risk = createRisk(tenant, "Leak", asset);
        String linked = createVulnerability(tenant, "Open port");
        long version = versionIn(putAsAdmin(tenant, RISKS + "/" + risk,
                riskUpdateBody("Leak", idArray(asset), "[]", idArray(linked), 0)));
        String foreign = createVulnerability(other, "Foreign port");
        String deleted = createVulnerability(tenant, "Closed port");
        mockMvc.perform(in(tenant, delete(VULNERABILITIES + "/" + deleted), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());
        String unknown = UUID.randomUUID().toString();

        // Goal: each kind of bad ID is refused on its own. Every pass sends the linked vulnerability plus one bad ID,
        // so the 422 must name only that bad ID and the stored link must survive all three refusals.
        for (String missing : List.of(foreign, deleted, unknown)) {
            putAsAdmin(tenant, RISKS + "/" + risk,
                            riskUpdateBody("Leak", idArray(asset), "[]", idArray(linked, missing), version))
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
