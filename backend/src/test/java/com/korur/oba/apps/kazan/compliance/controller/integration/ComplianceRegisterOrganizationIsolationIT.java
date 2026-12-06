package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

/**
 * The risk register never mixes organizations. The join tables carry no organization
 * key, so the service checks proven here are the only guard: a link to an asset,
 * control, pull request share or backup run of another organization answers 422 and
 * stores nothing, and an asset, risk or evidence item of another organization is
 * neither listed, changed nor deleted (404).
 */
class ComplianceRegisterOrganizationIsolationIT extends AbstractComplianceRegisterIT {

    @Test
    void riskLinks_assetOfAnotherOrganization_answers422AndLinksNothing() throws Exception {
        Tenant tenant = newTenant();
        Tenant other = newTenant();
        String foreignAsset = createAsset(other, "Foreign");
        String risk = createRisk(tenant, "Leak", createAsset(tenant, "AKS"));

        postAsAdmin(tenant, RISKS, riskBody("Leak", foreignAsset))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_072"))
                .andExpect(jsonPath("$.error.errorValues.assetIds[0]").value(foreignAsset));
        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/assets"), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":" + idArray(foreignAsset) + "}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_072"));

        assertThat(count("SELECT count(*) FROM kazan.compliance_risk_assets WHERE asset_id = ?::uuid",
                foreignAsset)).isZero();
    }

    @Test
    void controlAssets_assetOfAnotherOrganization_answers422() throws Exception {
        Tenant tenant = newTenant();
        Tenant other = newTenant();
        String foreignAsset = createAsset(other, "Foreign");
        String control = createControl(tenant, "Backups");

        mockMvc.perform(in(tenant, put(CONTROLS + "/" + control + "/assets"), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":" + idArray(foreignAsset) + "}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_072"));

        assertThat(count("SELECT count(*) FROM kazan.compliance_control_assets WHERE asset_id = ?::uuid",
                foreignAsset)).isZero();
    }

    @Test
    void evidenceSource_ofAnotherOrganization_answers422() throws Exception {
        Tenant tenant = newTenant();
        Tenant other = newTenant();
        UUID foreignShare = insertShare(other);
        UUID foreignRun = insertRun(other).runId();

        postAsAdmin(tenant, EVIDENCE, evidenceBody("PULL_REQUEST", "pullRequestId", foreignShare))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_074"))
                .andExpect(jsonPath("$.error.errorValues.sourceId").value(foreignShare.toString()));
        postAsAdmin(tenant, EVIDENCE, evidenceBody("BACKUP_RUN", "backupRunId", foreignRun))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_074"));

        assertThat(count("SELECT count(*) FROM kazan.compliance_evidence WHERE organization_id = ?",
                tenant.organization().getId())).isZero();
    }

    @Test
    void evidenceControls_controlOfAnotherOrganization_answers422() throws Exception {
        Tenant tenant = newTenant();
        Tenant other = newTenant();
        String foreignControl = createControl(other, "Foreign");
        String evidence = createFileEvidence(tenant);

        mockMvc.perform(in(tenant, put(EVIDENCE + "/" + evidence + "/controls"), jwtOf(tenant.admin().getUser()),
                        "{\"controlIds\":" + idArray(foreignControl) + "}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_076"))
                .andExpect(jsonPath("$.error.errorValues.controlIds[0]").value(foreignControl));

        assertThat(count("SELECT count(*) FROM kazan.compliance_evidence_controls WHERE control_id = ?::uuid",
                foreignControl)).isZero();
    }

    @Test
    void itemsOfAnotherOrganization_areNotListedChangedOrDeleted() throws Exception {
        Tenant tenant = newTenant();
        Tenant other = newTenant();
        String asset = createAsset(other, "Foreign");
        String risk = createRisk(other, "Foreign risk", asset);
        String evidence = createFileEvidence(other);

        mockMvc.perform(in(tenant, get(ASSETS), jwtOf(tenant.member().getUser()), null))
                .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(in(tenant, get(RISKS), jwtOf(tenant.member().getUser()), null))
                .andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(in(tenant, get(EVIDENCE), jwtOf(tenant.member().getUser()), null))
                .andExpect(jsonPath("$.data.length()").value(0));

        mockMvc.perform(in(tenant, put(ASSETS + "/" + asset), jwtOf(tenant.admin().getUser()),
                assetBody("Mine", null, null))).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_027"));
        mockMvc.perform(in(tenant, delete(RISKS + "/" + risk), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("KAZ_NOT_026"));
        mockMvc.perform(in(tenant, delete(EVIDENCE + "/" + evidence), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("KAZ_NOT_028"));

        assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE id = ?::uuid", risk)).isEqualTo(1);
        assertThat(count("SELECT count(*) FROM kazan.compliance_evidence WHERE id = ?::uuid", evidence))
                .isEqualTo(1);
    }
}
