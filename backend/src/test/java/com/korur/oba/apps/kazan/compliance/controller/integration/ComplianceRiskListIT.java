package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.ArrayList;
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
 * @updated 2026-12-07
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
     * @param requirement ID of requirement A.5.9, met by both controls linked to KRSK-03
     * @param firstControl ID of the first control linked to KRSK-03, meeting A.5.9
     * @param secondControl ID of the second control linked to KRSK-03, meeting A.5.9
     * @param vulnerability ID of the vulnerability linked to KRSK-04
     */
    private record Register(String firstAsset, String secondAsset, String requirement, String firstControl,
                            String secondControl, String vulnerability) {
    }

    /**
     * Purpose:
     * Builds a risk request on one asset with the given owner, scores, treatment and status.
     *
     * Bigger picture:
     * The list tests seed risks that differ in the fields they filter, sort and search on. A request carries no
     * approval: only the risk owner approves, so a seeded approval is written to the row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param title the risk title
     * @param ownerId user ID of the member who owns the risk
     * @param likelihood the likelihood, 1 to 5
     * @param impact the impact, 1 to 5
     * @param treatment the treatment
     * @param status the status
     * @param assetId ID of the asset
     * @return the JSON body
     */
    private static String body(String title, String ownerId, int likelihood, int impact, String treatment,
                               String status, String assetId) {
        return """
                {"title":"%s","ownerId":"%s","likelihood":%d,"impact":%d,"treatment":"%s","status":"%s",
                 "assetIds":["%s"]}""".formatted(title, ownerId, likelihood, impact, treatment, status, assetId);
    }

    /**
     * Purpose:
     * Turns a risk create body into an update body: the same fields and assets, the given control and
     * vulnerability lists, and the version the edit is based on.
     *
     * Bigger picture:
     * Controls and vulnerabilities are linked through the risk update, which carries every field, so the seeded
     * score, owner and status must be sent unchanged for the filters to see them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param createBody the body the risk was created with
     * @param controlIds the JSON array of control IDs
     * @param vulnerabilityIds the JSON array of vulnerability IDs
     * @param version the risk version the edit is based on
     * @return the JSON body
     */
    private static String withLinks(String createBody, String controlIds, String vulnerabilityIds, long version) {
        int end = createBody.lastIndexOf('}');
        return createBody.substring(0, end) + ",\"controlIds\":" + controlIds + ",\"vulnerabilityIds\":"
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
     * Creates a control that meets the given requirement through the API as the admin.
     *
     * Bigger picture:
     * A risk is treated by controls, and its requirements follow from them, so the filter tests need controls
     * that meet a seeded requirement.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param tenant the organization and its members
     * @param name the control name
     * @param requirementId ID of the requirement the control meets
     * @return the control ID
     * @throws Exception if the request cannot be performed
     */
    private String aControlMeeting(Tenant tenant, String name, String requirementId) throws Exception {
        String control = createControl(tenant, name);
        putAsAdmin(tenant, CONTROLS + "/" + control, "{\"name\":\"" + name + "\",\"expected\":\"expected\","
                + "\"weight\":5,\"requirementIds\":" + idArray(requirementId) + ",\"assetIds\":[],\"version\":0}")
                .andExpect(status().isOk());
        return control;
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
     * Seeds, with the tenant's OWNER as the CISO, its ADMIN as the CTO and its MEMBER as the Lead Engineer,
     * KRSK-01 "Data leak" (CISO, 16, REDUCTION, OPEN, first asset), KRSK-02 "100% outage" (CTO, 10,
     * TRANSFER, IN_TREATMENT, APPROVED, second asset), KRSK-03 "Backup_restore gap" (CISO, 16, AVOIDANCE, CONTROLLED,
     * first asset, two controls that both meet requirement A.5.9), KRSK-04 "Phishing" (Lead Engineer, 1, REDUCTION, OPEN, second asset, one
     * vulnerability) and KRSK-10 "Malware" (Lead Engineer, 6, REDUCTION, IN_TREATMENT, second asset). All but KRSK-02,
     * which its owner the CTO approved on 2026-11-18, are drafts.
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
        String ciso = tenant.owner().getUser().getId().toString();
        String cto = tenant.admin().getUser().getId().toString();
        String leadEngineer = tenant.member().getUser().getId().toString();
        create(tenant, body("Data leak", ciso, 4, 4, "REDUCTION", "OPEN", firstAsset));
        String second = create(tenant, body("100% outage", cto, 2, 5, "TRANSFER", "IN_TREATMENT", secondAsset));
        // The CTO owns KRSK-02 and approved it; a request cannot carry an approval, so the row is set directly.
        jdbcTemplate.update("UPDATE kazan.compliance_risks SET approval = 'APPROVED', approved_on = DATE '2026-11-18', "
                + "approved_by_id = ? WHERE id = ?::uuid", tenant.admin().getUser().getId(), second);
        String thirdBody = body("Backup_restore gap", ciso, 4, 4, "AVOIDANCE", "CONTROLLED", firstAsset);
        String third = create(tenant, thirdBody);
        String fourthBody = body("Phishing", leadEngineer, 1, 1, "REDUCTION", "OPEN", secondAsset);
        String fourth = create(tenant, fourthBody);
        jdbcTemplate.update("UPDATE shrine.key_sequences SET counter = 9 WHERE organization_id = ? AND kind = 'RISK'",
                tenant.organization().getId());
        create(tenant, body("Malware", leadEngineer, 3, 2, "REDUCTION", "IN_TREATMENT", secondAsset));

        String requirement = requirementId(tenant, "A.5.9");
        String firstControl = aControlMeeting(tenant, "Backup policy", requirement);
        String secondControl = aControlMeeting(tenant, "Backup review", requirement);
        putAsAdmin(tenant, RISKS + "/" + third, withLinks(thirdBody, idArray(firstControl, secondControl), "[]", 0))
                .andExpect(status().isOk());
        String vulnerability = createVulnerability(tenant, "Open port");
        putAsAdmin(tenant, RISKS + "/" + fourth, withLinks(fourthBody, "[]", idArray(vulnerability), 0))
                .andExpect(status().isOk());
        return new Register(firstAsset, secondAsset, requirement, firstControl, secondControl, vulnerability);
    }

    // -------------------------------------------------------------------------
    // Tests
    // -------------------------------------------------------------------------

    @Nested
    @DisplayName("Listing the risk register")
    class ListRisks {

        @Test
        @DisplayName("Without a filter a member reads every risk, the worst score first and equal scores by number")
        void noFilter_answersEveryRiskByScoreDescendingThenNumber() throws Exception {
            // Arrange: a new organization with the five seeded risks.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act: the member opens the risk list without a filter.
            ResultActions riskList = mockMvc.perform(in(tenant, get(RISKS), jwtOf(tenant.member().getUser()), null));
            List<String> keysInListOrder = keys(tenant, "");

            // Assert: all five risks come back, KRSK-01 first with score 16 and level CRITICAL.
            riskList.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(5))
                    .andExpect(jsonPath("$.data[0].key").value("KRSK-01"))
                    .andExpect(jsonPath("$.data[0].score").value(16))
                    .andExpect(jsonPath("$.data[0].level").value("CRITICAL"));
            assertThat(keysInListOrder).containsExactly("KRSK-01", "KRSK-03", "KRSK-02", "KRSK-10", "KRSK-04");
        }

        @Test
        @DisplayName("A key finds exactly its one risk in any letter case, and KRSK-1 never finds KRSK-10")
        void keyFilter_isExactAndIgnoresLetterCase() throws Exception {
            // Arrange: a new organization with the five seeded risks.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act: the member looks up a key in lower case, a two-digit key, a key prefix and an unknown key.
            List<String> lowerCaseKeyMatches = keys(tenant, "?key=krsk-01");
            List<String> twoDigitKeyMatches = keys(tenant, "?key=KRSK-10");
            List<String> keyPrefixMatches = keys(tenant, "?key=KRSK-1");
            List<String> unknownKeyMatches = keys(tenant, "?key=KRSK-99");

            // Assert: the full keys find their risk, the prefix and the unknown key find nothing.
            assertThat(lowerCaseKeyMatches).containsExactly("KRSK-01");
            assertThat(twoDigitKeyMatches).containsExactly("KRSK-10");
            assertThat(keyPrefixMatches).isEmpty();
            assertThat(unknownKeyMatches).isEmpty();
        }

        @Test
        @DisplayName("The search is trimmed, ignores letter case and matches part of the key or title, and treats percent and underscore as plain characters")
        void searchWords_matchKeyOrTitlePartlyAndTakeWildcardsLiterally() throws Exception {
            // Arrange: a new organization with the five seeded risks.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act: the member searches by a padded title word, a key prefix, a percent, an underscore and a word no risk has.
            List<String> titleMatches = searchKeys(tenant, " LEAK ");
            List<String> keyPrefixMatches = searchKeys(tenant, "krsk-1");
            List<String> percentMatches = searchKeys(tenant, "%");
            List<String> underscoreMatches = searchKeys(tenant, "_");
            List<String> noMatches = searchKeys(tenant, "nothing");

            // Assert: each search finds only the risk whose key or title holds the text.
            assertThat(titleMatches).containsExactly("KRSK-01");
            assertThat(keyPrefixMatches).containsExactly("KRSK-10");
            assertThat(percentMatches).containsExactly("KRSK-02");
            assertThat(underscoreMatches).containsExactly("KRSK-03");
            assertThat(noMatches).isEmpty();
        }

        @Test
        @DisplayName("Each filter alone keeps only the matching risks: status, treatment, approval, owner, asset, control, requirement and vulnerability")
        void eachFilterAlone_keepsOnlyTheMatchingRisks() throws Exception {
            // Arrange: a new organization with the five seeded risks and their links.
            Tenant tenant = newTenant();
            Register register = seed(tenant);

            // Act: the member filters the list by one field at a time.
            List<String> openRisks = keys(tenant, "?status=OPEN");
            List<String> avoidedRisks = keys(tenant, "?treatment=AVOIDANCE");
            List<String> approvedRisks = keys(tenant, "?approval=APPROVED");
            List<String> risksOwnedByTheCiso = keys(tenant, "?ownerId=" + tenant.owner().getUser().getId());
            List<String> risksOfAnUnknownOwner = keys(tenant, "?ownerId=" + UUID.randomUUID());
            List<String> risksOnTheFirstAsset = keys(tenant, "?assetId=" + register.firstAsset());
            List<String> risksOfTheRequirement = keys(tenant, "?requirementId=" + register.requirement());
            List<String> risksOfTheFirstControl = keys(tenant, "?controlId=" + register.firstControl());
            List<String> risksOfTheSecondControl = keys(tenant, "?controlId=" + register.secondControl());
            List<String> risksOfAnUnknownControl = keys(tenant, "?controlId=" + UUID.randomUUID());
            List<String> risksOfTheVulnerability = keys(tenant, "?vulnerabilityId=" + register.vulnerability());
            List<String> risksOnAnUnknownAsset = keys(tenant, "?assetId=" + UUID.randomUUID());

            // Assert: each filter keeps its risks, an unknown owner and an unknown asset find nothing.
            assertThat(openRisks).containsExactly("KRSK-01", "KRSK-04");
            assertThat(avoidedRisks).containsExactly("KRSK-03");
            assertThat(approvedRisks).containsExactly("KRSK-02");
            // The approved row names its approver, the owner who approved it, as a member.
            MvcResult approvedRow = mockMvc.perform(in(tenant, get(RISKS + "?approval=APPROVED"),
                    jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn();
            assertThat(JsonPath.<String>read(approvedRow.getResponse().getContentAsString(),
                    "$.data[0].approvedBy.id")).isEqualTo(tenant.admin().getUser().getId().toString());
            assertThat(risksOwnedByTheCiso).containsExactly("KRSK-01", "KRSK-03");
            assertThat(risksOfAnUnknownOwner).isEmpty();
            assertThat(risksOnTheFirstAsset).containsExactly("KRSK-01", "KRSK-03");
            // The requirement is met by two controls of the risk, yet the risk is listed once.
            assertThat(risksOfTheRequirement).containsExactly("KRSK-03");
            assertThat(risksOfTheFirstControl).containsExactly("KRSK-03");
            assertThat(risksOfTheSecondControl).containsExactly("KRSK-03");
            assertThat(risksOfAnUnknownControl).isEmpty();
            assertThat(risksOfTheVulnerability).containsExactly("KRSK-04");
            assertThat(risksOnAnUnknownAsset).isEmpty();
        }

        @Test
        @DisplayName("Combined filters, and a filter with the search, keep only the risks that match all of them")
        void combinedFilters_keepTheRisksMatchingAll() throws Exception {
            // Arrange: a new organization with the five seeded risks and their links.
            Tenant tenant = newTenant();
            Register register = seed(tenant);

            // Act: the member combines status and asset, owner and treatment, three filters, and approval with a search.
            List<String> openRisksOnTheFirstAsset = keys(tenant, "?status=OPEN&assetId=" + register.firstAsset());
            List<String> avoidedRisksOfTheCiso = keys(tenant,
                    "?ownerId=" + tenant.owner().getUser().getId() + "&treatment=AVOIDANCE");
            List<String> draftRisksInTreatmentOnTheSecondAsset = keys(tenant,
                    "?status=IN_TREATMENT&approval=DRAFT&assetId=" + register.secondAsset());
            List<String> approvedLeaks = keys(tenant, "?approval=APPROVED&search=leak");

            // Assert: only risks matching every condition come back.
            assertThat(openRisksOnTheFirstAsset).containsExactly("KRSK-01");
            assertThat(avoidedRisksOfTheCiso).containsExactly("KRSK-03");
            assertThat(draftRisksInTreatmentOnTheSecondAsset).containsExactly("KRSK-10");
            assertThat(approvedLeaks).isEmpty();
        }

        @Test
        @DisplayName("Sorting by title works both ways, sorting by key follows the number, and an unknown sort field keeps the default order")
        void sortByTitleOrKey_sortsAndAnUnknownSortFieldKeepsTheDefaultOrder() throws Exception {
            // Arrange: a new organization with the five seeded risks.
            Tenant tenant = newTenant();
            seed(tenant);

            // Act: the member sorts by title both ways, by key descending and by a field that does not exist.
            List<String> titleAscending = keys(tenant, "?sortBy=title");
            List<String> titleDescending = keys(tenant, "?sortBy=title&sortDirection=desc");
            List<String> keyDescending = keys(tenant, "?sortBy=key&sortDirection=desc");
            List<String> unknownSortField = keys(tenant, "?sortBy=nope");

            // Assert: each order is as expected, and the unknown field answers score descending then number.
            assertThat(titleAscending).containsExactly("KRSK-02", "KRSK-03", "KRSK-01", "KRSK-10", "KRSK-04");
            assertThat(titleDescending).containsExactly("KRSK-04", "KRSK-10", "KRSK-01", "KRSK-03", "KRSK-02");
            assertThat(keyDescending).containsExactly("KRSK-10", "KRSK-04", "KRSK-03", "KRSK-02", "KRSK-01");
            assertThat(unknownSortField).containsExactly("KRSK-01", "KRSK-03", "KRSK-02", "KRSK-10", "KRSK-04");
        }

        @Test
        @DisplayName("A deleted risk stays in the database for the audit trail but is left out of the list, the key filter, the search and the asset filter")
        void deletedRisk_isLeftOutOfEveryList() throws Exception {
            // Arrange: a new organization with the five seeded risks, of which the admin deletes KRSK-01.
            Tenant tenant = newTenant();
            Register register = seed(tenant);
            String firstRisk = read(mockMvc.perform(in(tenant, get(RISKS + "?key=KRSK-01"),
                    jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn(), "$.data[0].id");
            mockMvc.perform(in(tenant, delete(RISKS + "/" + firstRisk), jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk());

            // Act: the member lists all risks, looks up KRSK-01, searches its title and filters by its asset.
            List<String> allRisks = keys(tenant, "");
            List<String> deletedKeyMatches = keys(tenant, "?key=KRSK-01");
            List<String> deletedTitleMatches = searchKeys(tenant, "leak");
            List<String> risksOnTheFirstAsset = keys(tenant, "?assetId=" + register.firstAsset());

            // Assert: KRSK-01 shows up nowhere.
            assertThat(allRisks).containsExactly("KRSK-03", "KRSK-02", "KRSK-10", "KRSK-04");
            assertThat(deletedKeyMatches).isEmpty();
            assertThat(deletedTitleMatches).isEmpty();
            assertThat(risksOnTheFirstAsset).containsExactly("KRSK-03");
        }
    }

    @Nested
    @DisplayName("Editing a risk")
    class UpdateRisk {

        @Test
        @DisplayName("A vulnerability of another organization, a deleted one or an unknown ID is refused with 422 naming only that ID, and the stored link stays")
        void foreignDeletedOrUnknownVulnerability_isRefusedNamingItAndKeepsTheLink() throws Exception {
            // Arrange
            // A risk of our organization linked to one of its vulnerabilities.
            Tenant tenant = newTenant();
            Tenant otherOrganization = newTenant();
            String asset = createAsset(tenant, "AKS");
            String risk = createRisk(tenant, "Leak", asset);
            String linkedVulnerability = createVulnerability(tenant, "Open port");
            long version = versionIn(putAsAdmin(tenant, RISKS + "/" + risk,
                    riskUpdateBody(tenant, "Leak", idArray(asset), "[]", idArray(linkedVulnerability), 0)));
            // One vulnerability of another organization, one deleted vulnerability of ours and an ID that never existed.
            String foreignVulnerability = createVulnerability(otherOrganization, "Foreign port");
            String deletedVulnerability = createVulnerability(tenant, "Closed port");
            mockMvc.perform(in(tenant, delete(VULNERABILITIES + "/" + deletedVulnerability),
                            jwtOf(tenant.admin().getUser()), null))
                    .andExpect(status().isOk());
            String unknownVulnerability = UUID.randomUUID().toString();
            List<String> badVulnerabilities = List.of(foreignVulnerability, deletedVulnerability,
                    unknownVulnerability);

            // Act
            // Each bad ID is sent on its own next to the linked vulnerability, so every refusal can name only that ID.
            List<ResultActions> refusedEdits = new ArrayList<>();
            for (String badVulnerability : badVulnerabilities) {
                refusedEdits.add(putAsAdmin(tenant, RISKS + "/" + risk, riskUpdateBody(tenant, "Leak", idArray(asset), "[]",
                        idArray(linkedVulnerability, badVulnerability), version)));
            }
            // The member then lists the risks of the linked vulnerability.
            ResultActions risksOfTheLinkedVulnerability = mockMvc.perform(in(tenant,
                    get(RISKS + "?vulnerabilityId=" + linkedVulnerability), jwtOf(tenant.member().getUser()), null));

            // Assert
            // Every edit is refused with 422 KAZ_VAL_071 naming only its bad ID.
            for (int index = 0; index < refusedEdits.size(); index++) {
                refusedEdits.get(index)
                        .andExpect(status().isUnprocessableEntity())
                        .andExpect(jsonPath("$.error.code").value("KAZ_VAL_071"))
                        .andExpect(jsonPath("$.error.errorValues.vulnerabilityIds.length()").value(1))
                        .andExpect(jsonPath("$.error.errorValues.vulnerabilityIds[0]")
                                .value(badVulnerabilities.get(index)));
            }
            // The stored link survived all three refusals.
            risksOfTheLinkedVulnerability.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.length()").value(1))
                    .andExpect(jsonPath("$.data[0].vulnerabilities.length()").value(1))
                    .andExpect(jsonPath("$.data[0].vulnerabilities[0].id").value(linkedVulnerability));
        }
    }
}
