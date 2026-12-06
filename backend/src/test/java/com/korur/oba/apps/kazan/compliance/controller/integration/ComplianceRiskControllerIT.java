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

/**
 * Purpose:
 * Pins the risk endpoints against the migrated database: a create takes the next number, stores the score and
 * links its assets, the approval and acceptance rules answer 422, a full update replaces the assets, the three link
 * writes replace their sets (the requirements only within the named framework), an unknown framework answers 404,
 * and a delete hides the risk while its row and links stay in the database.
 *
 * Bigger picture:
 * The risk register is what an organization presents for ISO/IEC 27001 risk assessment and treatment, so every
 * risk sits on an asset, its score comes from the database, and a risk an audit cited is never lost.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceRiskControllerIT extends AbstractComplianceRegisterIT {

    // Endpoint of the framework requirements, seeded with ISO/IEC 27001:2022.
    private static final String REQUIREMENTS = "/kazan/compliance/requirements";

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
     * A risk can name the vulnerabilities that make it likely, so the link tests need a real one.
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
        MvcResult result = mockMvc.perform(in(tenant, post("/kazan/vulnerabilities"),
                        jwtOf(tenant.member().getUser()),
                        "{\"title\":\"%s\",\"description\":\"details\",\"impactScore\":9.1}".formatted(title)))
                .andExpect(status().isCreated()).andReturn();
        return read(result, "$.data.id");
    }

    /**
     * Purpose:
     * Pins that a create takes KRSK-01, stores the stripped title and score 12 (4 x 3), answers level HIGH
     * and links the asset with its criticality.
     *
     * Bigger picture:
     * The score is computed by the database from likelihood and impact, so the response and the row must agree.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void createRisk_validRequest_takesTheKeyScoreLevelAndAssets() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");

        postAsAdmin(tenant, RISKS, riskBody("  Leak  ", asset))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.key").value("KRSK-01"))
                .andExpect(jsonPath("$.data.title").value("Leak"))
                .andExpect(jsonPath("$.data.level").value("HIGH"))
                .andExpect(jsonPath("$.data.assets[0].id").value(asset))
                .andExpect(jsonPath("$.data.assets[0].criticality").value("HIGH"));

        assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE organization_id = ? AND score = 12",
                tenant.organization().getId())).isEqualTo(1);
    }

    /**
     * Purpose:
     * Pins that a risk without an asset answers 422 GEN_VAL_001.
     *
     * Bigger picture:
     * A risk is a scenario on an asset, so a risk on nothing is refused at the request level.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void createRisk_noAsset_answers422() throws Exception {
        Tenant tenant = newTenant();

        postAsAdmin(tenant, RISKS, riskBody("Leak")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    /**
     * Purpose:
     * Pins that an APPROVED risk without an approval date answers 422 KAZ_VAL_069.
     *
     * Bigger picture:
     * An approval by the risk owner must be dated, so the register shows when the treatment was accepted.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void createRisk_approvedWithoutDate_answers422() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");

        postAsAdmin(tenant, RISKS, riskBody("Leak", asset).replace("\"DRAFT\"", "\"APPROVED\""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_069"));
    }

    /**
     * Purpose:
     * Pins that an ACCEPTANCE treatment without a justification answers 422 KAZ_VAL_070.
     *
     * Bigger picture:
     * Accepting a risk instead of treating it must be justified, as ISO/IEC 27001 risk treatment expects.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void createRisk_acceptanceWithoutJustification_answers422() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");

        postAsAdmin(tenant, RISKS, riskBody("Leak", asset).replace("\"REDUCTION\"", "\"ACCEPTANCE\""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_070"));
    }

    /**
     * Purpose:
     * Pins that a full update changes the title, keeps KRSK-01 and keeps the old asset, even when the body still
     * names another asset.
     *
     * Bigger picture:
     * Links change only through the link replaces, so a field edit from an older client never drops or swaps an
     * asset, while the key stays the cited one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void updateRisk_assetIdsInTheBody_keepTheLinkedAssets() throws Exception {
        Tenant tenant = newTenant();
        String oldAsset = createAsset(tenant, "AKS");
        String newAsset = createAsset(tenant, "Laptop");
        String risk = createRisk(tenant, "Leak", oldAsset);

        mockMvc.perform(in(tenant, put(RISKS + "/" + risk), jwtOf(tenant.admin().getUser()),
                        withVersion(riskBody("Leak of data", newAsset), 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value("KRSK-01"))
                .andExpect(jsonPath("$.data.title").value("Leak of data"))
                .andExpect(jsonPath("$.data.assets.length()").value(1))
                .andExpect(jsonPath("$.data.assets[0].id").value(oldAsset));
    }

    /**
     * Purpose:
     * Pins that the risk asset replace swaps the first asset for the second.
     *
     * Bigger picture:
     * A replace sets the full list, so the links are exactly what the client sent.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void setRiskAssets_replacesTheAssets() throws Exception {
        Tenant tenant = newTenant();
        String first = createAsset(tenant, "AKS");
        String second = createAsset(tenant, "Laptop");
        String risk = createRisk(tenant, "Leak", first);

        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/assets"), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":" + idArray(second) + ",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.assets.length()").value(1))
                .andExpect(jsonPath("$.data.assets[0].id").value(second));
    }

    /**
     * Purpose:
     * Pins that replacing the ISO/IEC 27001:2022 requirements of a risk swaps A.5.9 for A.8.13, and that the
     * risk answers the control linked to A.8.13.
     *
     * Bigger picture:
     * Controls of a risk are derived from its requirements on every read, so they follow the replaced list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void setRiskRequirements_replacesTheFrameworkRequirementsAndDerivesTheirControls() throws Exception {
        Tenant tenant = newTenant();
        String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
        String a59 = requirementId(tenant, "A.5.9");
        String a813 = requirementId(tenant, "A.8.13");
        String control = createControl(tenant, "Backups");
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + control + "/requirements"), jwtOf(tenant.admin().getUser()),
                "{\"frameworkKey\":\"ISO27001:2022\",\"requirementIds\":" + idArray(a813) + ",\"version\":0}"))
                .andExpect(status().isOk());
        long linked = versionIn(mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/requirements"),
                jwtOf(tenant.admin().getUser()),
                "{\"frameworkKey\":\"ISO27001:2022\",\"requirementIds\":" + idArray(a59) + ",\"version\":0}")));

        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/requirements"), jwtOf(tenant.admin().getUser()),
                        "{\"frameworkKey\":\"ISO27001:2022\",\"requirementIds\":" + idArray(a813)
                                + ",\"version\":" + linked + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requirements.length()").value(1))
                .andExpect(jsonPath("$.data.requirements[0].code").value("A.8.13"))
                .andExpect(jsonPath("$.data.controls[0].id").value(control));
    }

    /**
     * Purpose:
     * Pins that a requirement replace naming an unknown framework answers 404 KAZ_NOT_025.
     *
     * Bigger picture:
     * Requirements are replaced per framework, so a wrong framework key must be reported, not treated as empty.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void setRiskRequirements_unknownFramework_answers404() throws Exception {
        Tenant tenant = newTenant();
        String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));

        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/requirements"), jwtOf(tenant.admin().getUser()),
                        "{\"frameworkKey\":\"NOPE:1\",\"requirementIds\":[],\"version\":0}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_025"));
    }

    /**
     * Purpose:
     * Pins that the vulnerability replace links the vulnerability and answers it with severity CRITICAL.
     *
     * Bigger picture:
     * The register shows which known weaknesses make a risk likely and how severe they are.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void setRiskVulnerabilities_replacesTheVulnerabilities() throws Exception {
        Tenant tenant = newTenant();
        String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
        String vulnerability = createVulnerability(tenant, "Open port");

        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/vulnerabilities"), jwtOf(tenant.admin().getUser()),
                        "{\"vulnerabilityIds\":" + idArray(vulnerability) + ",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vulnerabilities[0].id").value(vulnerability))
                .andExpect(jsonPath("$.data.vulnerabilities[0].severity").value("CRITICAL"));
    }

    /**
     * Purpose:
     * Pins that a delete leaves the risk row marked deleted with its asset and vulnerability links, hides it from
     * the list, answers 404 on a later update or delete, and frees its asset for deletion.
     *
     * Bigger picture:
     * A risk an audit cited must stay retrievable in the database, so the delete is a soft delete.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void deleteRisk_hidesTheRiskAndKeepsItsRowAndLinks() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");
        String risk = createRisk(tenant, "Leak", asset);
        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/vulnerabilities"), jwtOf(tenant.admin().getUser()),
                "{\"vulnerabilityIds\":" + idArray(createVulnerability(tenant, "Open port")) + ",\"version\":0}"))
                .andExpect(status().isOk());

        mockMvc.perform(in(tenant, delete(RISKS + "/" + risk), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE id = ?::uuid AND deleted", risk))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM kazan.compliance_risk_assets WHERE risk_id = ?::uuid", risk))
                .isEqualTo(1);
        assertThat(count("SELECT count(*) FROM kazan.compliance_risk_vulnerabilities WHERE risk_id = ?::uuid", risk))
                .isEqualTo(1);
        mockMvc.perform(in(tenant, get(RISKS), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(in(tenant, put(RISKS + "/" + risk), jwtOf(tenant.admin().getUser()), riskUpdateBody("Leak")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_026"));
        mockMvc.perform(in(tenant, delete(RISKS + "/" + risk), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound());

        // A deleted risk no longer holds its asset, so the asset delete passes.
        mockMvc.perform(in(tenant, delete(ASSETS + "/" + asset), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());
    }
}
