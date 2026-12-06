package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Frameworks, requirements, applicability and control links against the Flyway-migrated database: the SoA
 * rows and their filters and sorts, the readiness of a framework, setting applicability with its justification
 * rule, replacing a control's links within one framework, and the isolation of every organization's decisions
 * and links. Seeded rows are global; a second framework for the cross-framework cases is inserted with a key no
 * other test uses.
 */
class ComplianceFrameworkControllerIT extends AbstractTenantIT {

    private static final String FRAMEWORKS = "/kazan/compliance/frameworks";
    private static final String REQUIREMENTS = "/kazan/compliance/requirements";
    private static final String CONTROLS = "/kazan/compliance/controls";
    private static final String ISO = "ISO27001:2022";

    // --- Helpers ---

    private String requirementId(String code) {
        return jdbcTemplate.queryForObject("SELECT id::text FROM kazan.compliance_requirements WHERE key = ?",
                String.class, ISO + "/" + code);
    }

    private String createControl(Tenant tenant, String name, String outcome) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"%s\",\"expected\":\"expected\",\"weight\":5,\"outcome\":\"%s\"}"
                                .formatted(name, outcome)))
                .andExpect(status().isCreated()).andReturn();
        return read(result, "$.data.id");
    }

    private static String linksBody(String frameworkKey, String... requirementIds) {
        List<String> quoted = new ArrayList<>();
        for (String id : requirementIds) {
            quoted.add("\"" + id + "\"");
        }
        String ids = String.join(",", quoted);
        return "{\"frameworkKey\":\"%s\",\"requirementIds\":[%s]}".formatted(frameworkKey, ids);
    }

    private MvcResult link(Tenant tenant, String controlId, String body) throws Exception {
        return mockMvc.perform(in(tenant, put(CONTROLS + "/" + controlId + "/requirements"),
                jwtOf(tenant.admin().getUser()), body)).andReturn();
    }

    private MvcResult setApplicability(Tenant tenant, String requirementId, String body) throws Exception {
        return mockMvc.perform(in(tenant, put(REQUIREMENTS + "/" + requirementId + "/applicability"),
                jwtOf(tenant.admin().getUser()), body)).andReturn();
    }

    private String listJson(Tenant tenant, String query) throws Exception {
        return mockMvc.perform(in(tenant, get(REQUIREMENTS + query), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    private List<String> listCodes(Tenant tenant, String query) throws Exception {
        return JsonPath.read(listJson(tenant, query), "$.data[*].code");
    }

    private String isoReadiness(Tenant tenant, String field) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, get(FRAMEWORKS).param("key", ISO),
                jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn();
        return read(result, "$.data[0].readiness." + field);
    }

    /** A second framework with one requirement, under a key no other test uses; returns the requirement id. */
    private String insertOtherFramework(String key) {
        UUID frameworkId = jdbcTemplate.queryForObject("""
                INSERT INTO kazan.compliance_frameworks (key, name, version, publisher)
                VALUES (?, 'Test framework', '1', 'Test') RETURNING id
                """, UUID.class, key);
        return jdbcTemplate.queryForObject("""
                INSERT INTO kazan.compliance_requirements (framework_id, key, code, title, description, guidance)
                VALUES (?, ? || '/1.1', '1.1', 'Test requirement', 'Asks a test.', 'Meet the test.')
                RETURNING id::text
                """, String.class, frameworkId, key);
    }

    private long linkCount(String controlId) {
        return count("SELECT count(*) FROM kazan.compliance_control_requirements WHERE control_id = ?::uuid",
                controlId);
    }

    // --- Lists ---

    @Test
    void listRequirements_freshOrganization_93RowsInDocumentOrderAllApplicableAndNotImplemented() throws Exception {
        Tenant tenant = newTenant();

        String json = listJson(tenant, "?frameworkKey=iso27001:2022");

        List<String> codes = JsonPath.read(json, "$.data[*].code");
        assertThat(codes).hasSize(93);
        assertThat(codes.getFirst()).isEqualTo("A.5.1");
        assertThat(codes.getLast()).isEqualTo("A.8.34");
        assertThat(JsonPath.<List<Boolean>>read(json, "$.data[*].applicable")).containsOnly(true);
        assertThat(JsonPath.<List<String>>read(json, "$.data[*].status")).containsOnly("NOT_IMPLEMENTED");
        assertThat(JsonPath.<String>read(json, "$.data[71].key")).isEqualTo(ISO + "/A.8.13");
        assertThat(JsonPath.<String>read(json, "$.data[71].frameworkKey")).isEqualTo(ISO);
        assertThat(JsonPath.<String>read(json, "$.data[71].theme")).isEqualTo("TECHNOLOGICAL");
        assertThat(JsonPath.<String>read(json, "$.data[71].description")).startsWith("Backups of information");
        assertThat(JsonPath.<String>read(json, "$.data[71].guidance")).isNotBlank();
        assertThat(JsonPath.<List<Object>>read(json, "$.data[71].controls")).isEmpty();
        assertThat(JsonPath.<Object>read(json, "$.data[71].justification")).isNull();
        assertThat(JsonPath.<Object>read(json, "$.data[71].applicabilityUpdatedAt")).isNull();
    }

    @Test
    void listFrameworks_keyIsExactCaseIgnoredAndSearchPartial() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, get(FRAMEWORKS).param("key", "iso27001:2022"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].key").value(ISO))
                .andExpect(jsonPath("$.data[0].name").value("ISO/IEC 27001"))
                .andExpect(jsonPath("$.data[0].readiness.requirementCount").value(93))
                .andExpect(jsonPath("$.data[0].readiness.applicableCount").value(93))
                .andExpect(jsonPath("$.data[0].readiness.notImplementedCount").value(93))
                .andExpect(jsonPath("$.data[0].readiness.readinessPercentage").value(0));
        mockMvc.perform(in(tenant, get(FRAMEWORKS).param("key", "ISO27001"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
        MvcResult search = mockMvc.perform(in(tenant, get(FRAMEWORKS).param("search", "iec 270"),
                jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn();
        assertThat(JsonPath.<List<String>>read(search.getResponse().getContentAsString(), "$.data[*].key")).contains(ISO);
    }

    @Test
    void listRequirements_searchIsPartialCaseIgnoredAndLiteralForWildcards() throws Exception {
        Tenant tenant = newTenant();

        assertThat(listCodes(tenant, "?frameworkKey=" + ISO + "&search=BACKUP")).containsExactly("A.8.13");
        assertThat(listCodes(tenant, "?frameworkKey=" + ISO + "&search=a.8.1")).hasSize(11).contains("A.8.1", "A.8.19");
        assertThat(listCodes(tenant, "?frameworkKey=" + ISO + "&search=%25")).isEmpty();
        assertThat(listCodes(tenant, "?frameworkKey=" + ISO + "&search=_")).isEmpty();
        assertThat(listCodes(tenant, "?frameworkKey=unknown")).isEmpty();
    }

    @Test
    void listRequirements_keyIsExactCaseIgnoredAndSearchMatchesKeyAndDescription() throws Exception {
        Tenant tenant = newTenant();

        assertThat(listCodes(tenant, "?key=iso27001:2022/a.8.13")).containsExactly("A.8.13");
        assertThat(listCodes(tenant, "?key=" + ISO + "/A.8.1")).containsExactly("A.8.1");
        assertThat(listCodes(tenant, "?key=A.8.13")).isEmpty();
        assertThat(listCodes(tenant, "?frameworkKey=" + ISO + "&search=LEAST")).containsExactly("A.5.15");
        assertThat(listCodes(tenant, "?search=27001:2022/A.8.13")).containsExactly("A.8.13");
    }

    @Test
    void listRequirements_noSortBy_ordersCodesNaturally() throws Exception {
        Tenant tenant = newTenant();

        List<String> codes = listCodes(tenant, "?frameworkKey=" + ISO);

        assertThat(codes.subList(0, 11)).containsExactly("A.5.1", "A.5.2", "A.5.3", "A.5.4", "A.5.5", "A.5.6",
                "A.5.7", "A.5.8", "A.5.9", "A.5.10", "A.5.11");
    }

    @Test
    void listRequirements_sortByCodeDescending_reversesTheNaturalOrder() throws Exception {
        Tenant tenant = newTenant();

        List<String> codes = listCodes(tenant, "?frameworkKey=" + ISO + "&sortBy=code&sortDirection=desc");

        assertThat(codes.subList(0, 3)).containsExactly("A.8.34", "A.8.33", "A.8.32");
        assertThat(codes.subList(codes.size() - 11, codes.size())).containsExactly("A.5.11", "A.5.10", "A.5.9",
                "A.5.8", "A.5.7", "A.5.6", "A.5.5", "A.5.4", "A.5.3", "A.5.2", "A.5.1");
    }

    @Test
    void listRequirements_sortByTitleIsAppliedAndAnUnknownSortFallsBackToDocumentOrder() throws Exception {
        Tenant tenant = newTenant();

        assertThat(listCodes(tenant, "?frameworkKey=" + ISO + "&sortBy=title").getFirst()).isEqualTo("A.5.10");
        assertThat(listCodes(tenant, "?frameworkKey=" + ISO + "&sortBy=title&sortDirection=desc").getFirst())
                .isEqualTo("A.7.6");
        assertThat(listCodes(tenant, "?frameworkKey=" + ISO + "&sortBy=nonsense").getFirst()).isEqualTo("A.5.1");
    }

    // --- Applicability ---

    @Test
    void setRequirementApplicability_notApplicableWithoutJustification_is422AndWritesNothing() throws Exception {
        Tenant tenant = newTenant();
        String id = requirementId("A.7.1");

        MvcResult missing = setApplicability(tenant, id, "{\"applicable\":false}");
        MvcResult blank = setApplicability(tenant, id, "{\"applicable\":false,\"justification\":\"   \"}");

        assertThat(missing.getResponse().getStatus()).isEqualTo(422);
        assertThat(read(missing, "$.error.code")).isEqualTo("KAZ_VAL_067");
        assertThat(read(blank, "$.error.code")).isEqualTo("KAZ_VAL_067");
        assertThat(count("SELECT count(*) FROM kazan.compliance_applicabilities WHERE organization_id = ?",
                tenant.organization().getId())).isZero();
    }

    @Test
    void setRequirementApplicability_missingApplicable_is422AndUnknownRequirementIs404() throws Exception {
        Tenant tenant = newTenant();

        MvcResult missing = setApplicability(tenant, requirementId("A.7.1"), "{\"justification\":\"x\"}");
        MvcResult unknown = setApplicability(tenant, UUID.randomUUID().toString(), "{\"applicable\":true}");

        assertThat(missing.getResponse().getStatus()).isEqualTo(422);
        assertThat(read(missing, "$.error.code")).isEqualTo("GEN_VAL_001");
        assertThat(unknown.getResponse().getStatus()).isEqualTo(404);
        assertThat(read(unknown, "$.error.code")).isEqualTo("KAZ_NOT_024");
    }

    @Test
    void setRequirementApplicability_excludeThenInclude_keepsTheRowAndRecordsWhoDecided() throws Exception {
        Tenant tenant = newTenant();
        String id = requirementId("A.7.1");

        mockMvc.perform(in(tenant, put(REQUIREMENTS + "/" + id + "/applicability"), jwtOf(tenant.admin().getUser()),
                        "{\"applicable\":false,\"justification\":\"  No premises; everyone works remotely.  \"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.code").value("A.7.1"))
                .andExpect(jsonPath("$.data.applicable").value(false))
                .andExpect(jsonPath("$.data.justification").value("No premises; everyone works remotely."))
                .andExpect(jsonPath("$.data.status").value("NOT_APPLICABLE"))
                .andExpect(jsonPath("$.data.applicabilityUpdatedById").value(tenant.admin().getUser().getId().toString()))
                .andExpect(jsonPath("$.data.applicabilityUpdatedAt").isNotEmpty());

        assertThat(listCodes(tenant, "?frameworkKey=" + ISO + "&applicable=false")).containsExactly("A.7.1");
        assertThat(listCodes(tenant, "?frameworkKey=" + ISO + "&applicable=true")).hasSize(92).doesNotContain("A.7.1");
        assertThat(isoReadiness(tenant, "notApplicableCount")).isEqualTo("1");
        assertThat(isoReadiness(tenant, "applicableCount")).isEqualTo("92");

        mockMvc.perform(in(tenant, put(REQUIREMENTS + "/" + id + "/applicability"), jwtOf(tenant.owner().getUser()),
                        "{\"applicable\":true}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.applicable").value(true))
                .andExpect(jsonPath("$.data.justification").doesNotExist())
                .andExpect(jsonPath("$.data.status").value("NOT_IMPLEMENTED"))
                .andExpect(jsonPath("$.data.applicabilityUpdatedById").value(tenant.owner().getUser().getId().toString()));

        assertThat(count("SELECT count(*) FROM kazan.compliance_applicabilities WHERE organization_id = ? "
                        + "AND applicable AND created_by_id = ? AND updated_by_id = ?",
                tenant.organization().getId(), tenant.admin().getUser().getId(), tenant.owner().getUser().getId()))
                .isEqualTo(1);
        assertThat(listCodes(tenant, "?frameworkKey=" + ISO + "&applicable=false")).isEmpty();
    }

    @Test
    void setRequirementApplicability_ofAnotherOrganization_isNeverRead() throws Exception {
        Tenant a = newTenant();
        Tenant b = newTenant();
        String id = requirementId("A.7.2");

        assertThat(setApplicability(b, id, "{\"applicable\":false,\"justification\":\"Not ours\"}")
                .getResponse().getStatus()).isEqualTo(200);

        assertThat(listCodes(a, "?frameworkKey=" + ISO + "&applicable=false")).isEmpty();
        assertThat(isoReadiness(a, "notApplicableCount")).isEqualTo("0");
        assertThat(listCodes(b, "?frameworkKey=" + ISO + "&applicable=false")).containsExactly("A.7.2");
    }

    @Test
    void insertApplicability_blankOrNullJustification_violatesTheCheck() {
        Tenant tenant = newTenant();

        assertThatThrownBy(() -> jdbcTemplate.update("INSERT INTO kazan.compliance_applicabilities "
                        + "(organization_id, requirement_id, applicable, justification) VALUES (?, ?::uuid, false, '  ')",
                tenant.organization().getId(), requirementId("A.7.3")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("compliance_applicabilities_justification_ck");
        assertThatThrownBy(() -> jdbcTemplate.update("INSERT INTO kazan.compliance_applicabilities "
                        + "(organization_id, requirement_id, applicable) VALUES (?, ?::uuid, false)",
                tenant.organization().getId(), requirementId("A.7.3")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("compliance_applicabilities_justification_ck");
    }

    // --- Links ---

    @Test
    void setControlRequirements_linksDerivesStatusAndReadinessAndCollapsesDuplicates() throws Exception {
        Tenant tenant = newTenant();
        String passing = createControl(tenant, "Backups", "PASS");
        String failing = createControl(tenant, "Restore drill", "FAIL");
        String backup = requirementId("A.8.13");
        String policies = requirementId("A.5.1");

        mockMvc.perform(in(tenant, put(CONTROLS + "/" + passing + "/requirements"), jwtOf(tenant.admin().getUser()),
                        linksBody(ISO, backup, backup, policies)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].code").value("A.5.1"))
                .andExpect(jsonPath("$.data[1].key").value(ISO + "/A.8.13"))
                .andExpect(jsonPath("$.data[1].title").value("Information backup"));
        assertThat(linkCount(passing)).isEqualTo(2);

        String json = listJson(tenant, "?frameworkKey=" + ISO + "&search=A.8.13");
        assertThat(JsonPath.<String>read(json, "$.data[0].status")).isEqualTo("IMPLEMENTED");
        assertThat(JsonPath.<List<String>>read(json, "$.data[0].controls[*].id")).containsExactly(passing);
        assertThat(JsonPath.<String>read(json, "$.data[0].controls[0].outcome")).isEqualTo("PASS");
        assertThat(JsonPath.<String>read(json, "$.data[0].controls[0].name")).isEqualTo("Backups");

        assertThat(link(tenant, failing, linksBody(ISO, backup)).getResponse().getStatus()).isEqualTo(200);

        json = listJson(tenant, "?frameworkKey=" + ISO + "&search=A.8.13");
        assertThat(JsonPath.<String>read(json, "$.data[0].status")).isEqualTo("NOT_IMPLEMENTED");
        assertThat(JsonPath.<List<String>>read(json, "$.data[0].controls[*].id")).containsExactly(passing, failing);
        assertThat(isoReadiness(tenant, "implementedCount")).isEqualTo("1");
        assertThat(isoReadiness(tenant, "partiallyImplementedCount")).isEqualTo("0");
        assertThat(isoReadiness(tenant, "notImplementedCount")).isEqualTo("92");
        assertThat(isoReadiness(tenant, "readinessPercentage")).isEqualTo("1");
    }

    @Test
    void setControlRequirements_replaceWithinOneFramework_leavesOtherFrameworksAndEmptyUnlinks() throws Exception {
        Tenant tenant = newTenant();
        String otherKey = "T-" + uniqueSuffix();
        String otherRequirement = insertOtherFramework(otherKey);
        String control = createControl(tenant, "Backups", "PASS");
        String backup = requirementId("A.8.13");

        assertThat(link(tenant, control, linksBody(ISO, backup)).getResponse().getStatus()).isEqualTo(200);
        assertThat(link(tenant, control, linksBody(otherKey.toLowerCase(), otherRequirement)).getResponse().getStatus())
                .isEqualTo(200);
        assertThat(linkCount(control)).isEqualTo(2);

        MvcResult cleared = link(tenant, control, linksBody(ISO));

        assertThat(cleared.getResponse().getStatus()).isEqualTo(200);
        assertThat(JsonPath.<List<Object>>read(cleared.getResponse().getContentAsString(), "$.data")).isEmpty();
        assertThat(count("SELECT count(*) FROM kazan.compliance_control_requirements WHERE control_id = ?::uuid "
                + "AND requirement_id = ?::uuid", control, otherRequirement)).isEqualTo(1);
        assertThat(linkCount(control)).isEqualTo(1);
    }

    @Test
    void setControlRequirements_replaceAddsAndRemovesWithinTheFramework() throws Exception {
        Tenant tenant = newTenant();
        String control = createControl(tenant, "Backups", "PASS");
        String backup = requirementId("A.8.13");
        String logging = requirementId("A.8.15");
        link(tenant, control, linksBody(ISO, backup));

        mockMvc.perform(in(tenant, put(CONTROLS + "/" + control + "/requirements"), jwtOf(tenant.owner().getUser()),
                linksBody(ISO, backup, logging))).andExpect(status().isOk());
        assertThat(linkCount(control)).isEqualTo(2);

        link(tenant, control, linksBody(ISO, logging));

        assertThat(linkCount(control)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM kazan.compliance_control_requirements WHERE control_id = ?::uuid "
                + "AND requirement_id = ?::uuid", control, logging)).isEqualTo(1);
    }

    @Test
    void setControlRequirements_refusesOtherFrameworksUnknownFrameworksAndForeignControls() throws Exception {
        Tenant tenant = newTenant();
        Tenant other = newTenant();
        String otherRequirement = insertOtherFramework("T-" + uniqueSuffix());
        String control = createControl(tenant, "Backups", "PASS");
        String foreignControl = createControl(other, "Theirs", "PASS");
        String backup = requirementId("A.8.13");
        String unknownId = UUID.randomUUID().toString();

        MvcResult wrongFramework = link(tenant, control, linksBody(ISO, backup, otherRequirement, unknownId));
        MvcResult unknownFramework = link(tenant, control, linksBody("NIS2", backup));
        MvcResult foreign = link(tenant, foreignControl, linksBody(ISO, backup));
        MvcResult missingIds = link(tenant, control, "{\"frameworkKey\":\"" + ISO + "\"}");

        assertThat(wrongFramework.getResponse().getStatus()).isEqualTo(422);
        assertThat(read(wrongFramework, "$.error.code")).isEqualTo("KAZ_VAL_068");
        assertThat(JsonPath.<List<String>>read(wrongFramework.getResponse().getContentAsString(),
                "$.error.errorValues.requirementIds")).containsExactlyInAnyOrder(otherRequirement, unknownId);
        assertThat(unknownFramework.getResponse().getStatus()).isEqualTo(404);
        assertThat(read(unknownFramework, "$.error.code")).isEqualTo("KAZ_NOT_025");
        assertThat(foreign.getResponse().getStatus()).isEqualTo(404);
        assertThat(read(foreign, "$.error.code")).isEqualTo("KAZ_NOT_020");
        assertThat(missingIds.getResponse().getStatus()).isEqualTo(422);
        assertThat(linkCount(control)).isZero();
        assertThat(linkCount(foreignControl)).isZero();
    }

    @Test
    void deleteControl_removesItsLinks() throws Exception {
        Tenant tenant = newTenant();
        String control = createControl(tenant, "Backups", "PASS");
        link(tenant, control, linksBody(ISO, requirementId("A.8.13")));
        assertThat(linkCount(control)).isEqualTo(1);

        mockMvc.perform(in(tenant, delete(CONTROLS + "/" + control), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        assertThat(linkCount(control)).isZero();
    }

    @Test
    void insertLink_samePairTwice_violatesThePrimaryKey() throws Exception {
        Tenant tenant = newTenant();
        String control = createControl(tenant, "Backups", "PASS");
        String backup = requirementId("A.8.13");
        link(tenant, control, linksBody(ISO, backup));

        assertThatThrownBy(() -> jdbcTemplate.update("INSERT INTO kazan.compliance_control_requirements "
                        + "(control_id, requirement_id) VALUES (?::uuid, ?::uuid)", control, backup))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("compliance_control_requirements_pk");
    }

    @Test
    void linksOfAnotherOrganization_neverAppearInTheSoaOrReadiness() throws Exception {
        Tenant a = newTenant();
        Tenant b = newTenant();
        String theirs = createControl(b, "Theirs", "PASS");
        link(b, theirs, linksBody(ISO, requirementId("A.8.13")));

        String json = listJson(a, "?frameworkKey=" + ISO + "&search=A.8.13");

        assertThat(JsonPath.<List<Object>>read(json, "$.data[0].controls")).isEmpty();
        assertThat(JsonPath.<String>read(json, "$.data[0].status")).isEqualTo("NOT_IMPLEMENTED");
        assertThat(isoReadiness(a, "implementedCount")).isEqualTo("0");
        assertThat(isoReadiness(b, "implementedCount")).isEqualTo("1");
    }
}
