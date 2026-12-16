package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Checks the version guard of every asset, risk and evidence write and of the control asset replace: a write
 * based on an older version answers 409 with the stored version and changes nothing, and a write based on the
 * stored version answers 200 and bumps it by one.
 *
 * Bigger picture:
 * Two admins who opened the same register item must not overwrite each other unseen. The client sends back the
 * version of its last read and shows a reload hint on 409, so the answer must carry the version that is stored.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@DisplayName("Register version conflicts")
class ComplianceRegisterVersionConflictIT extends AbstractComplianceRegisterIT {

    /**
     * Purpose:
     * Builds a FILE evidence edit with the given title and version.
     *
     * Bigger picture:
     * An edit that changes no field writes no row and keeps the version, so each edit in these tests sends a new
     * title to make the bump visible.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param title the evidence title
     * @param version the version the edit is based on
     * @return the JSON body
     */
    private static String anEvidenceEdit(String title, long version) {
        return """
                {"title":"%s","type":"FILE","collectedAt":"2026-12-01","controlIds":[],"version":%d}""".formatted(title,
                version);
    }

    @Nested
    @DisplayName("Editing an asset")
    class UpdateAsset {

        @Test
        @DisplayName("An asset edit based on an older version is refused with 409 KAZ_STA_032 naming the stored version and changes nothing, while an edit based on the stored version succeeds and bumps it, so a stale edit cannot undo another admin's change")
        void staleEdit_isRefusedWithTheStoredVersion_currentEditBumpsIt() throws Exception {
            // Arrange
            // The organization has one asset at version 0.
            Tenant tenant = newTenant();
            User admin = tenant.admin().getUser();
            String assetId = createAsset(tenant, "AKS");
            // Another admin's edit renames it to Second and moves it to version 1.
            mockMvc.perform(in(tenant, put(ASSETS + "/" + assetId), jwtOf(admin),
                            withVersion(assetBody(tenant, "Second", null, null), 0)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.version").value(1));

            // Act
            // The admin sends an edit still based on version 0.
            ResultActions staleEdit = mockMvc.perform(in(tenant, put(ASSETS + "/" + assetId), jwtOf(admin),
                    withVersion(assetBody(tenant, "Stale", null, null), 0)));
            long secondNameCount = count(
                    "SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid AND name = 'Second'", assetId);
            // The admin reloads and sends an edit based on version 1.
            ResultActions currentEdit = mockMvc.perform(in(tenant, put(ASSETS + "/" + assetId), jwtOf(admin),
                    withVersion(assetBody(tenant, "Third", null, null), 1)));

            // Assert
            // The stale edit is refused with 409 KAZ_STA_032 naming the asset and the stored version.
            staleEdit.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("KAZ_STA_032"))
                    .andExpect(jsonPath("$.error.errorValues.assetId").value(assetId))
                    .andExpect(jsonPath("$.error.errorValues.version").value(1));
            // The stale edit kept the stored name.
            assertThat(secondNameCount).isEqualTo(1);
            // The current edit succeeds and bumps the version to 2.
            currentEdit.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.name").value("Third"))
                    .andExpect(jsonPath("$.data.version").value(2));
        }
    }

    @Nested
    @DisplayName("Editing a risk")
    class UpdateRisk {

        @Test
        @DisplayName("A risk edit based on an older version is refused with 409 KAZ_STA_033 naming the stored version and changes nothing, while an edit based on the stored version succeeds and bumps it, so a stale edit cannot restore an old assessment")
        void staleEdit_isRefusedWithTheStoredVersion_currentEditBumpsIt() throws Exception {
            // Arrange
            // The organization has one risk at version 0 on its asset.
            Tenant tenant = newTenant();
            User admin = tenant.admin().getUser();
            String assetId = createAsset(tenant, "AKS");
            String riskId = createRisk(tenant, "Leak", assetId);
            // Another admin's edit retitles it to Second and moves it to version 1.
            mockMvc.perform(in(tenant, put(RISKS + "/" + riskId), jwtOf(admin),
                            riskUpdateBody(tenant, "Second", idArray(assetId), "[]", "[]", 0)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.version").value(1));

            // Act
            // The admin sends an edit still based on version 0.
            ResultActions staleEdit = mockMvc.perform(in(tenant, put(RISKS + "/" + riskId), jwtOf(admin),
                    riskUpdateBody(tenant, "Stale", idArray(assetId), "[]", "[]", 0)));
            long secondTitleCount = count(
                    "SELECT count(*) FROM kazan.compliance_risks WHERE id = ?::uuid AND title = 'Second'", riskId);
            // The admin reloads and sends an edit based on version 1.
            ResultActions currentEdit = mockMvc.perform(in(tenant, put(RISKS + "/" + riskId), jwtOf(admin),
                    riskUpdateBody(tenant, "Third", idArray(assetId), "[]", "[]", 1)));

            // Assert
            // The stale edit is refused with 409 KAZ_STA_033 naming the risk and the stored version.
            staleEdit.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("KAZ_STA_033"))
                    .andExpect(jsonPath("$.error.errorValues.riskId").value(riskId))
                    .andExpect(jsonPath("$.error.errorValues.version").value(1));
            // The stale edit kept the stored title.
            assertThat(secondTitleCount).isEqualTo(1);
            // The current edit succeeds and bumps the version to 2.
            currentEdit.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.title").value("Third"))
                    .andExpect(jsonPath("$.data.version").value(2));
        }

        @Test
        @DisplayName("A risk edit of the assets based on an older version is refused with 409 KAZ_STA_033 and keeps the stored link, while an edit based on the stored version relinks and bumps it, so a stale asset list cannot undo a link change")
        void staleAssetEdit_isRefusedAndKeepsTheLink_currentAssetEditRelinksAndBumps() throws Exception {
            // Arrange
            // The organization has two assets and a risk at version 0 on the first.
            Tenant tenant = newTenant();
            User admin = tenant.admin().getUser();
            String firstAssetId = createAsset(tenant, "AKS");
            String secondAssetId = createAsset(tenant, "Laptop");
            String riskId = createRisk(tenant, "Leak", firstAssetId);
            // Another admin's edit moves the risk to the second asset and to version 1.
            mockMvc.perform(in(tenant, put(RISKS + "/" + riskId), jwtOf(admin),
                            riskUpdateBody(tenant, "Leak", idArray(secondAssetId), "[]", "[]", 0)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.version").value(1));

            // Act
            // The admin moves the risk back to the first asset, still based on version 0.
            ResultActions staleEdit = mockMvc.perform(in(tenant, put(RISKS + "/" + riskId), jwtOf(admin),
                    riskUpdateBody(tenant, "Leak", idArray(firstAssetId), "[]", "[]", 0)));
            long secondLinkCount = count("SELECT count(*) FROM kazan.compliance_risk_assets WHERE risk_id = ?::uuid "
                    + "AND asset_id = ?::uuid", riskId, secondAssetId);
            // The admin reloads and sends the same move based on version 1.
            ResultActions currentEdit = mockMvc.perform(in(tenant, put(RISKS + "/" + riskId), jwtOf(admin),
                    riskUpdateBody(tenant, "Leak", idArray(firstAssetId), "[]", "[]", 1)));

            // Assert
            // The stale edit is refused with 409 KAZ_STA_033 naming the stored version.
            staleEdit.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("KAZ_STA_033"))
                    .andExpect(jsonPath("$.error.errorValues.version").value(1));
            // The stale edit kept the link to the second asset.
            assertThat(secondLinkCount).isEqualTo(1);
            // The current edit puts the risk on the first asset and bumps the version to 2.
            currentEdit.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.assets[0].id").value(firstAssetId))
                    .andExpect(jsonPath("$.data.version").value(2));
        }
    }

    @Nested
    @DisplayName("Editing an evidence item")
    class UpdateEvidence {

        @Test
        @DisplayName("An evidence edit based on an older version is refused with 409 KAZ_STA_034 naming the stored version, while an edit based on the stored version succeeds and bumps it, so a stale edit cannot swap the proof back")
        void staleEdit_isRefusedWithTheStoredVersion_currentEditBumpsIt() throws Exception {
            // Arrange
            // The organization has one FILE evidence item at version 0.
            Tenant tenant = newTenant();
            User admin = tenant.admin().getUser();
            String evidenceId = createFileEvidence(tenant);
            String evidencePath = EVIDENCE + "/" + evidenceId;
            // Another admin's edit retitles it to Second and moves it to version 1.
            mockMvc.perform(in(tenant, put(evidencePath), jwtOf(admin), anEvidenceEdit("Second", 0)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.version").value(1));

            // Act
            // The admin sends an edit still based on version 0.
            ResultActions staleEdit = mockMvc.perform(in(tenant, put(evidencePath), jwtOf(admin),
                    anEvidenceEdit("Stale", 0)));
            // The admin reloads and sends an edit based on version 1.
            ResultActions currentEdit = mockMvc.perform(in(tenant, put(evidencePath), jwtOf(admin),
                    anEvidenceEdit("Third", 1)));

            // Assert
            // The stale edit is refused with 409 KAZ_STA_034 naming the evidence and the stored version.
            staleEdit.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("KAZ_STA_034"))
                    .andExpect(jsonPath("$.error.errorValues.evidenceId").value(evidenceId))
                    .andExpect(jsonPath("$.error.errorValues.version").value(1));
            // The current edit succeeds and bumps the version to 2.
            currentEdit.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.title").value("Third"))
                    .andExpect(jsonPath("$.data.version").value(2));
            // The stored title is the current edit's.
            long thirdTitleCount = count(
                    "SELECT count(*) FROM kazan.compliance_evidence WHERE id = ?::uuid AND title = 'Third'", evidenceId);
            assertThat(thirdTitleCount).isEqualTo(1);
        }

        @Test
        @DisplayName("An evidence edit of the controls based on an older version is refused with 409 KAZ_STA_034 and keeps the stored link, while an edit based on the stored version relinks and bumps it, so a stale control list cannot undo a link change")
        void staleControlEdit_isRefusedAndKeepsTheLink_currentControlEditRelinksAndBumps() throws Exception {
            // Arrange
            // The organization has one FILE evidence item at version 0 and two controls.
            Tenant tenant = newTenant();
            User admin = tenant.admin().getUser();
            String evidenceId = createFileEvidence(tenant);
            String firstControlId = createControl(tenant, "Backups");
            String secondControlId = createControl(tenant, "Logging");
            String evidencePath = EVIDENCE + "/" + evidenceId;
            // Another admin's edit links the first control and moves the item to version 1.
            mockMvc.perform(in(tenant, put(evidencePath), jwtOf(admin),
                            evidenceUpdateBody("FILE", null, null, idArray(firstControlId), 0)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.version").value(1));

            // Act
            // The admin links the second control instead, still based on version 0.
            ResultActions staleEdit = mockMvc.perform(in(tenant, put(evidencePath), jwtOf(admin),
                    evidenceUpdateBody("FILE", null, null, idArray(secondControlId), 0)));
            long firstLinkCount = count("SELECT count(*) FROM kazan.compliance_evidence_controls "
                    + "WHERE evidence_id = ?::uuid AND control_id = ?::uuid", evidenceId, firstControlId);
            // The admin reloads and sends the same change based on version 1.
            ResultActions currentEdit = mockMvc.perform(in(tenant, put(evidencePath), jwtOf(admin),
                    evidenceUpdateBody("FILE", null, null, idArray(secondControlId), 1)));

            // Assert
            // The stale edit is refused with 409 KAZ_STA_034 naming the stored version.
            staleEdit.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("KAZ_STA_034"))
                    .andExpect(jsonPath("$.error.errorValues.version").value(1));
            // The stale edit kept the link to the first control.
            assertThat(firstLinkCount).isEqualTo(1);
            // The current edit links the second control and bumps the version to 2.
            currentEdit.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.controls[0].id").value(secondControlId))
                    .andExpect(jsonPath("$.data.version").value(2));
        }
    }

    @Nested
    @DisplayName("Editing a control")
    class UpdateControl {

        @Test
        @DisplayName("A control edit of the assets based on an older version is refused with 409 KAZ_STA_031 and keeps the stored link, while an edit based on the stored version relinks and stores the bump, so a stale asset list cannot undo a link change")
        void staleAssetEdit_isRefusedAndKeepsTheLink_currentAssetEditRelinksAndBumps() throws Exception {
            // Arrange
            // The organization has two assets and one control at version 0.
            Tenant tenant = newTenant();
            User admin = tenant.admin().getUser();
            String firstAssetId = createAsset(tenant, "AKS");
            String secondAssetId = createAsset(tenant, "Laptop");
            String controlId = createControl(tenant, "Backups");
            String controlPath = CONTROLS + "/" + controlId;
            // Another admin's edit links the first asset and moves the control to version 1.
            mockMvc.perform(in(tenant, put(controlPath), jwtOf(admin),
                            controlUpdateBody("Backups", idArray(firstAssetId), 0)))
                    .andExpect(status().isOk());
            assertThat(controlVersion(controlId)).isEqualTo(1);

            // Act
            // The admin links the second asset instead, still based on version 0.
            ResultActions staleEdit = mockMvc.perform(in(tenant, put(controlPath), jwtOf(admin),
                    controlUpdateBody("Backups", idArray(secondAssetId), 0)));
            long firstLinkCount = count("SELECT count(*) FROM kazan.compliance_control_assets "
                    + "WHERE control_id = ?::uuid AND asset_id = ?::uuid", controlId, firstAssetId);
            // The admin reloads and sends the same change based on version 1.
            ResultActions currentEdit = mockMvc.perform(in(tenant, put(controlPath), jwtOf(admin),
                    controlUpdateBody("Backups", idArray(secondAssetId), 1)));

            // Assert
            // The stale edit is refused with 409 KAZ_STA_031 naming the control and the stored version.
            staleEdit.andExpect(status().isConflict())
                    .andExpect(jsonPath("$.error.code").value("KAZ_STA_031"))
                    .andExpect(jsonPath("$.error.errorValues.controlId").value(controlId))
                    .andExpect(jsonPath("$.error.errorValues.version").value(1));
            // The stale edit kept the link to the first asset.
            assertThat(firstLinkCount).isEqualTo(1);
            // The current edit succeeds and stores version 2.
            currentEdit.andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.version").value(2));
            // The control answer carries no assets, so the new link is read from the database.
            long secondLinkCount = count("SELECT count(*) FROM kazan.compliance_control_assets "
                    + "WHERE control_id = ?::uuid AND asset_id = ?::uuid", controlId, secondAssetId);
            assertThat(secondLinkCount).isEqualTo(1);
        }
    }
}
