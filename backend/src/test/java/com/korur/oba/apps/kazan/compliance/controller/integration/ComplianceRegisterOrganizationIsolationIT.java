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
 * Purpose:
 * Pins that the risk register never mixes organizations: a link to an asset, control, pull request share or
 * backup run of another organization answers 422 and stores nothing, and an asset, risk or evidence item of another
 * organization is neither listed, changed nor deleted (404).
 *
 * Bigger picture:
 * The join tables carry no organization key, so the service checks proven here are the only guard between
 * tenants that keep their ISMS records in the same database.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceRegisterOrganizationIsolationIT extends AbstractComplianceRegisterIT {

    /**
     * Purpose:
     * Pins that a risk create and a risk asset replace naming an asset of another organization answer 422
     * KAZ_VAL_072 with the asset ID, and that no link row names that asset.
     *
     * Bigger picture:
     * A risk on a foreign asset would expose that asset to the wrong tenant and corrupt both risk registers.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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
                        "{\"assetIds\":" + idArray(foreignAsset) + ",\"version\":0}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_072"));

        assertThat(count("SELECT count(*) FROM kazan.compliance_risk_assets WHERE asset_id = ?::uuid",
                foreignAsset)).isZero();
    }

    /**
     * Purpose:
     * Pins that a control asset replace naming an asset of another organization answers 422 KAZ_VAL_072 and
     * stores no link.
     *
     * Bigger picture:
     * A control may only protect assets of its own organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void controlAssets_assetOfAnotherOrganization_answers422() throws Exception {
        Tenant tenant = newTenant();
        Tenant other = newTenant();
        String foreignAsset = createAsset(other, "Foreign");
        String control = createControl(tenant, "Backups");

        mockMvc.perform(in(tenant, put(CONTROLS + "/" + control + "/assets"), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":" + idArray(foreignAsset) + ",\"version\":0}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_072"));

        assertThat(count("SELECT count(*) FROM kazan.compliance_control_assets WHERE asset_id = ?::uuid",
                foreignAsset)).isZero();
    }

    /**
     * Purpose:
     * Pins that evidence naming a pull request share or a backup run of another organization answers 422
     * KAZ_VAL_074 with the source ID, and that the organization stores no evidence.
     *
     * Bigger picture:
     * Proof must come from the organization's own records, never from another tenant's.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that an evidence control replace naming a control of another organization answers 422
     * KAZ_VAL_076 with the control ID and stores no link.
     *
     * Bigger picture:
     * Evidence may only prove controls of its own organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void evidenceControls_controlOfAnotherOrganization_answers422() throws Exception {
        Tenant tenant = newTenant();
        Tenant other = newTenant();
        String foreignControl = createControl(other, "Foreign");
        String evidence = createFileEvidence(tenant);

        mockMvc.perform(in(tenant, put(EVIDENCE + "/" + evidence + "/controls"), jwtOf(tenant.admin().getUser()),
                        "{\"controlIds\":" + idArray(foreignControl) + ",\"version\":0}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_076"))
                .andExpect(jsonPath("$.error.errorValues.controlIds[0]").value(foreignControl));

        assertThat(count("SELECT count(*) FROM kazan.compliance_evidence_controls WHERE control_id = ?::uuid",
                foreignControl)).isZero();
    }

    /**
     * Purpose:
     * Pins that the asset, risk and evidence lists leave out the other organization's items, that an update or
     * delete of them answers 404, and that their rows stay.
     *
     * Bigger picture:
     * A foreign item must look like it does not exist, so neither its presence nor its content leaks across tenants.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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
                withVersion(assetBody("Mine", null, null), 0))).andExpect(status().isNotFound())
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
