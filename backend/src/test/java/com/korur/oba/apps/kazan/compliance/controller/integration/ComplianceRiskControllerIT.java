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
 * The risk endpoints against the migrated database: a create takes the next number,
 * stores the score and links its assets, the approval and acceptance rules answer 422,
 * a full update replaces the assets, the three link writes replace their sets (the
 * requirements only within the named framework), an unknown framework answers 404, and
 * a delete hides the risk while its row and links stay in the database.
 */
class ComplianceRiskControllerIT extends AbstractComplianceRegisterIT {

    private static final String REQUIREMENTS = "/kazan/compliance/requirements";

    private String requirementId(Tenant tenant, String code) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, get(REQUIREMENTS + "?key=ISO27001:2022/" + code),
                jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn();
        return read(result, "$.data[0].id");
    }

    private String createVulnerability(Tenant tenant, String title) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, post("/kazan/vulnerabilities"),
                        jwtOf(tenant.member().getUser()),
                        "{\"title\":\"%s\",\"description\":\"details\",\"impactScore\":9.1}".formatted(title)))
                .andExpect(status().isCreated()).andReturn();
        return read(result, "$.data.id");
    }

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

    @Test
    void createRisk_noAsset_answers422() throws Exception {
        Tenant tenant = newTenant();

        postAsAdmin(tenant, RISKS, riskBody("Leak")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    void createRisk_approvedWithoutDate_answers422() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");

        postAsAdmin(tenant, RISKS, riskBody("Leak", asset).replace("\"DRAFT\"", "\"APPROVED\""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_069"));
    }

    @Test
    void createRisk_acceptanceWithoutJustification_answers422() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");

        postAsAdmin(tenant, RISKS, riskBody("Leak", asset).replace("\"REDUCTION\"", "\"ACCEPTANCE\""))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_070"));
    }

    @Test
    void updateRisk_newAssets_replaceTheOldOnes() throws Exception {
        Tenant tenant = newTenant();
        String oldAsset = createAsset(tenant, "AKS");
        String newAsset = createAsset(tenant, "Laptop");
        String risk = createRisk(tenant, "Leak", oldAsset);

        mockMvc.perform(in(tenant, put(RISKS + "/" + risk), jwtOf(tenant.admin().getUser()),
                        riskBody("Leak of data", newAsset)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value("KRSK-01"))
                .andExpect(jsonPath("$.data.title").value("Leak of data"))
                .andExpect(jsonPath("$.data.assets.length()").value(1))
                .andExpect(jsonPath("$.data.assets[0].id").value(newAsset));
    }

    @Test
    void setRiskAssets_replacesTheAssets() throws Exception {
        Tenant tenant = newTenant();
        String first = createAsset(tenant, "AKS");
        String second = createAsset(tenant, "Laptop");
        String risk = createRisk(tenant, "Leak", first);

        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/assets"), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":" + idArray(second) + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.assets.length()").value(1))
                .andExpect(jsonPath("$.data.assets[0].id").value(second));
    }

    @Test
    void setRiskRequirements_replacesTheFrameworkRequirementsAndDerivesTheirControls() throws Exception {
        Tenant tenant = newTenant();
        String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
        String a59 = requirementId(tenant, "A.5.9");
        String a813 = requirementId(tenant, "A.8.13");
        String control = createControl(tenant, "Backups");
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + control + "/requirements"), jwtOf(tenant.admin().getUser()),
                "{\"frameworkKey\":\"ISO27001:2022\",\"requirementIds\":" + idArray(a813) + "}"))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/requirements"), jwtOf(tenant.admin().getUser()),
                "{\"frameworkKey\":\"ISO27001:2022\",\"requirementIds\":" + idArray(a59) + "}"))
                .andExpect(status().isOk());

        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/requirements"), jwtOf(tenant.admin().getUser()),
                        "{\"frameworkKey\":\"ISO27001:2022\",\"requirementIds\":" + idArray(a813) + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.requirements.length()").value(1))
                .andExpect(jsonPath("$.data.requirements[0].code").value("A.8.13"))
                .andExpect(jsonPath("$.data.controls[0].id").value(control));
    }

    @Test
    void setRiskRequirements_unknownFramework_answers404() throws Exception {
        Tenant tenant = newTenant();
        String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));

        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/requirements"), jwtOf(tenant.admin().getUser()),
                        "{\"frameworkKey\":\"NOPE:1\",\"requirementIds\":[]}"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_025"));
    }

    @Test
    void setRiskVulnerabilities_replacesTheVulnerabilities() throws Exception {
        Tenant tenant = newTenant();
        String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));
        String vulnerability = createVulnerability(tenant, "Open port");

        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/vulnerabilities"), jwtOf(tenant.admin().getUser()),
                        "{\"vulnerabilityIds\":" + idArray(vulnerability) + "}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.vulnerabilities[0].id").value(vulnerability))
                .andExpect(jsonPath("$.data.vulnerabilities[0].severity").value("CRITICAL"));
    }

    @Test
    void deleteRisk_hidesTheRiskAndKeepsItsRowAndLinks() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");
        String risk = createRisk(tenant, "Leak", asset);
        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/vulnerabilities"), jwtOf(tenant.admin().getUser()),
                "{\"vulnerabilityIds\":" + idArray(createVulnerability(tenant, "Open port")) + "}"))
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
        mockMvc.perform(in(tenant, put(RISKS + "/" + risk), jwtOf(tenant.admin().getUser()), riskBody("Leak", asset)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_026"));
        mockMvc.perform(in(tenant, delete(RISKS + "/" + risk), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound());

        // A deleted risk no longer holds its asset, so the asset delete passes.
        mockMvc.perform(in(tenant, delete(ASSETS + "/" + asset), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());
    }
}
