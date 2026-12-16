package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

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
 * @updated 2026-12-07
 */
@DisplayName("Risk register organization isolation")
class ComplianceRegisterOrganizationIsolationIT extends AbstractComplianceRegisterIT {

    @Nested
    @DisplayName("Creating a risk")
    class CreateRisk {

        @Test
        @DisplayName("A risk on an asset of another organization is refused with 422 KAZ_VAL_072 naming the asset, and no link to it is stored")
        void riskOnAForeignAsset_isRefusedNamingTheAssetAndLinksNothing() throws Exception {
            // Arrange: another organization owns an asset.
            Tenant tenant = newTenant();
            Tenant otherTenant = newTenant();
            String foreignAssetId = createAsset(otherTenant, "Foreign");

            // Act: the admin creates a risk on the foreign asset.
            ResultActions create = postAsAdmin(tenant, RISKS, riskBody(tenant, "Leak", foreignAssetId));

            // Assert
            // The create is refused with 422 KAZ_VAL_072 naming the foreign asset.
            create.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_072"))
                    .andExpect(jsonPath("$.error.errorValues.assetIds[0]").value(foreignAssetId));
            // No risk link names the foreign asset.
            long linkCount = count("SELECT count(*) FROM kazan.compliance_risk_assets WHERE asset_id = ?::uuid",
                    foreignAssetId);
            assertThat(linkCount).isZero();
        }
    }

    @Nested
    @DisplayName("Editing a risk")
    class UpdateRisk {

        @Test
        @DisplayName("A risk edit that adds an asset of another organization is refused with 422 KAZ_VAL_072 naming the asset, and no link to it is stored")
        void editAddingAForeignAsset_isRefusedNamingTheAssetAndLinksNothing() throws Exception {
            // Arrange
            // Another organization owns an asset.
            Tenant tenant = newTenant();
            Tenant otherTenant = newTenant();
            String foreignAssetId = createAsset(otherTenant, "Foreign");
            // The organization has a risk on its own asset.
            String assetId = createAsset(tenant, "AKS");
            String riskId = createRisk(tenant, "Leak", assetId);

            // Act: the admin edits the risk to sit on its own asset and the foreign one.
            ResultActions edit = putAsAdmin(tenant, RISKS + "/" + riskId,
                    riskUpdateBody(tenant, "Leak", idArray(assetId, foreignAssetId), "[]", "[]", 0));

            // Assert
            // The edit is refused with 422 KAZ_VAL_072 naming the foreign asset.
            edit.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_072"))
                    .andExpect(jsonPath("$.error.errorValues.assetIds[0]").value(foreignAssetId));
            // No risk link names the foreign asset.
            long linkCount = count("SELECT count(*) FROM kazan.compliance_risk_assets WHERE asset_id = ?::uuid",
                    foreignAssetId);
            assertThat(linkCount).isZero();
        }
    }

    @Nested
    @DisplayName("Editing a control")
    class UpdateControl {

        @Test
        @DisplayName("A control edit that protects an asset of another organization is refused with 422 KAZ_VAL_072, and no link to it is stored")
        void controlProtectingAForeignAsset_isRefusedAndLinksNothing() throws Exception {
            // Arrange: another organization owns an asset, and the organization has a control.
            Tenant tenant = newTenant();
            Tenant otherTenant = newTenant();
            String foreignAssetId = createAsset(otherTenant, "Foreign");
            String controlId = createControl(tenant, "Backups");

            // Act: the admin edits the control to protect the foreign asset.
            ResultActions edit = putAsAdmin(tenant, CONTROLS + "/" + controlId,
                    controlUpdateBody("Backups", idArray(foreignAssetId), 0));

            // Assert
            // The edit is refused with 422 KAZ_VAL_072.
            edit.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_072"));
            // No control link names the foreign asset.
            long linkCount = count("SELECT count(*) FROM kazan.compliance_control_assets WHERE asset_id = ?::uuid",
                    foreignAssetId);
            assertThat(linkCount).isZero();
        }
    }

    @Nested
    @DisplayName("Creating an evidence item")
    class CreateEvidence {

        @Test
        @DisplayName("Evidence from a pull request share of another organization is refused with 422 KAZ_VAL_074 naming the share, and nothing is stored")
        void evidenceFromAForeignPullRequest_isRefusedNamingTheSourceAndStoresNothing() throws Exception {
            // Arrange: another organization has a pull request share.
            Tenant tenant = newTenant();
            Tenant otherTenant = newTenant();
            UUID foreignShareId = insertShare(otherTenant);

            // Act: the admin records evidence from the foreign share.
            ResultActions create = postAsAdmin(tenant, EVIDENCE,
                    evidenceBody("PULL_REQUEST", "pullRequestId", foreignShareId));

            // Assert
            // The create is refused with 422 KAZ_VAL_074 naming the foreign share.
            create.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_074"))
                    .andExpect(jsonPath("$.error.errorValues.sourceId").value(foreignShareId.toString()));
            // The organization stores no evidence.
            long evidenceCount = count("SELECT count(*) FROM kazan.compliance_evidence WHERE organization_id = ?",
                    tenant.organization().getId());
            assertThat(evidenceCount).isZero();
        }

        @Test
        @DisplayName("Evidence from a backup run of another organization is refused with 422 KAZ_VAL_074, and nothing is stored")
        void evidenceFromAForeignBackupRun_isRefusedAndStoresNothing() throws Exception {
            // Arrange: another organization has a backup run.
            Tenant tenant = newTenant();
            Tenant otherTenant = newTenant();
            UUID foreignRunId = insertRun(otherTenant).runId();

            // Act: the admin records evidence from the foreign run.
            ResultActions create = postAsAdmin(tenant, EVIDENCE,
                    evidenceBody("BACKUP_RUN", "backupRunId", foreignRunId));

            // Assert
            // The create is refused with 422 KAZ_VAL_074.
            create.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_074"));
            // The organization stores no evidence.
            long evidenceCount = count("SELECT count(*) FROM kazan.compliance_evidence WHERE organization_id = ?",
                    tenant.organization().getId());
            assertThat(evidenceCount).isZero();
        }
    }

    @Nested
    @DisplayName("Editing an evidence item")
    class UpdateEvidence {

        @Test
        @DisplayName("An evidence edit that proves a control of another organization is refused with 422 KAZ_VAL_076 naming the control, and no link to it is stored")
        void evidenceProvingAForeignControl_isRefusedNamingTheControlAndLinksNothing() throws Exception {
            // Arrange: another organization has a control, and the organization has a FILE evidence item.
            Tenant tenant = newTenant();
            Tenant otherTenant = newTenant();
            String foreignControlId = createControl(otherTenant, "Foreign");
            String evidenceId = createFileEvidence(tenant);

            // Act: the admin edits the evidence to prove the foreign control.
            ResultActions edit = putAsAdmin(tenant, EVIDENCE + "/" + evidenceId,
                    evidenceUpdateBody("FILE", null, null, idArray(foreignControlId), 0));

            // Assert
            // The edit is refused with 422 KAZ_VAL_076 naming the foreign control.
            edit.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("KAZ_VAL_076"))
                    .andExpect(jsonPath("$.error.errorValues.controlIds[0]").value(foreignControlId));
            // No evidence link names the foreign control.
            long linkCount = count(
                    "SELECT count(*) FROM kazan.compliance_evidence_controls WHERE control_id = ?::uuid",
                    foreignControlId);
            assertThat(linkCount).isZero();
        }
    }

    @Nested
    @DisplayName("Listing the registers")
    class ListRegisters {

        @Test
        @DisplayName("The asset, risk and evidence lists leave out the items of another organization, so their presence does not leak")
        void itemsOfAnotherOrganization_areNotListed() throws Exception {
            // Arrange: another organization has an asset, a risk on it and an evidence item.
            Tenant tenant = newTenant();
            Tenant otherTenant = newTenant();
            String foreignAssetId = createAsset(otherTenant, "Foreign");
            createRisk(otherTenant, "Foreign risk", foreignAssetId);
            createFileEvidence(otherTenant);

            // Act: a member of the organization lists its assets, risks and evidence.
            ResultActions assetList = mockMvc.perform(in(tenant, get(ASSETS), jwtOf(tenant.member().getUser()), null));
            ResultActions riskList = mockMvc.perform(in(tenant, get(RISKS), jwtOf(tenant.member().getUser()), null));
            ResultActions evidenceList = mockMvc.perform(in(tenant, get(EVIDENCE),
                    jwtOf(tenant.member().getUser()), null));

            // Assert: every list is empty.
            assetList.andExpect(jsonPath("$.data.length()").value(0));
            riskList.andExpect(jsonPath("$.data.length()").value(0));
            evidenceList.andExpect(jsonPath("$.data.length()").value(0));
        }
    }

    @Nested
    @DisplayName("Editing an asset")
    class UpdateAsset {

        @Test
        @DisplayName("Editing an asset of another organization is answered with 404 KAZ_NOT_027, as if it did not exist")
        void foreignAsset_isNotFound() throws Exception {
            // Arrange: another organization owns an asset.
            Tenant tenant = newTenant();
            Tenant otherTenant = newTenant();
            String foreignAssetId = createAsset(otherTenant, "Foreign");

            // Act: the admin of the organization edits the foreign asset.
            ResultActions edit = mockMvc.perform(in(tenant, put(ASSETS + "/" + foreignAssetId),
                    jwtOf(tenant.admin().getUser()), withVersion(assetBody(tenant, "Mine", null, null), 0)));

            // Assert: the edit is answered with 404 KAZ_NOT_027.
            edit.andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.error.code").value("KAZ_NOT_027"));
        }
    }

    @Nested
    @DisplayName("Deleting a risk")
    class DeleteRisk {

        @Test
        @DisplayName("Deleting a risk of another organization is answered with 404 KAZ_NOT_026, and the risk stays")
        void foreignRisk_isNotFoundAndKept() throws Exception {
            // Arrange: another organization has a risk on its asset.
            Tenant tenant = newTenant();
            Tenant otherTenant = newTenant();
            String foreignAssetId = createAsset(otherTenant, "Foreign");
            String foreignRiskId = createRisk(otherTenant, "Foreign risk", foreignAssetId);

            // Act: the admin of the organization deletes the foreign risk.
            ResultActions deletion = mockMvc.perform(in(tenant, delete(RISKS + "/" + foreignRiskId),
                    jwtOf(tenant.admin().getUser()), null));

            // Assert
            // The delete is answered with 404 KAZ_NOT_026.
            deletion.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("KAZ_NOT_026"));
            // The risk row is still there.
            long riskCount = count("SELECT count(*) FROM kazan.compliance_risks WHERE id = ?::uuid", foreignRiskId);
            assertThat(riskCount).isEqualTo(1);
        }
    }

    @Nested
    @DisplayName("Deleting an evidence item")
    class DeleteEvidence {

        @Test
        @DisplayName("Deleting an evidence item of another organization is answered with 404 KAZ_NOT_028, and the item stays")
        void foreignEvidence_isNotFoundAndKept() throws Exception {
            // Arrange: another organization has a FILE evidence item.
            Tenant tenant = newTenant();
            Tenant otherTenant = newTenant();
            String foreignEvidenceId = createFileEvidence(otherTenant);

            // Act: the admin of the organization deletes the foreign evidence.
            ResultActions deletion = mockMvc.perform(in(tenant, delete(EVIDENCE + "/" + foreignEvidenceId),
                    jwtOf(tenant.admin().getUser()), null));

            // Assert
            // The delete is answered with 404 KAZ_NOT_028.
            deletion.andExpect(status().isNotFound()).andExpect(jsonPath("$.error.code").value("KAZ_NOT_028"));
            // The evidence row is still there.
            long evidenceCount = count("SELECT count(*) FROM kazan.compliance_evidence WHERE id = ?::uuid",
                    foreignEvidenceId);
            assertThat(evidenceCount).isEqualTo(1);
        }
    }
}
