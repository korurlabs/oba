package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;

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
 * @updated 2026-12-06
 */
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
    private static String evidenceEdit(String title, long version) {
        return """
                {"title":"%s","type":"FILE","collectedAt":"2026-12-01","version":%d}""".formatted(title, version);
    }

    /**
     * Purpose:
     * Pins that an asset edit based on version 0 after another edit answers 409 KAZ_STA_032 with version 1 and
     * keeps the stored name, and that an edit based on version 1 answers 200 with version 2.
     *
     * Bigger picture:
     * An asset edit replaces every field, so a stale edit would silently undo the other admin's change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if a request cannot be performed or its body read
     */
    @Test
    void updateAsset_staleVersionIs409WithTheStoredVersion_currentVersionIs200AndBumpsIt() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        String id = createAsset(tenant, "AKS");
        mockMvc.perform(in(tenant, put(ASSETS + "/" + id), jwtOf(admin), withVersion(assetBody("Second", null, null), 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(1));

        mockMvc.perform(in(tenant, put(ASSETS + "/" + id), jwtOf(admin), withVersion(assetBody("Stale", null, null), 0)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_032"))
                .andExpect(jsonPath("$.error.errorValues.assetId").value(id))
                .andExpect(jsonPath("$.error.errorValues.version").value(1));
        assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid AND name = 'Second'", id))
                .isEqualTo(1);

        mockMvc.perform(in(tenant, put(ASSETS + "/" + id), jwtOf(admin), withVersion(assetBody("Third", null, null), 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Third"))
                .andExpect(jsonPath("$.data.version").value(2));
    }

    /**
     * Purpose:
     * Pins that a risk edit based on version 0 after another edit answers 409 KAZ_STA_033 with version 1 and
     * keeps the stored title, and that an edit based on version 1 answers 200 with version 2.
     *
     * Bigger picture:
     * A risk edit sets the score and the treatment, so a stale edit would silently restore an old assessment.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if a request cannot be performed or its body read
     */
    @Test
    void updateRisk_staleVersionIs409WithTheStoredVersion_currentVersionIs200AndBumpsIt() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        String asset = createAsset(tenant, "AKS");
        String risk = createRisk(tenant, "Leak", asset);
        mockMvc.perform(in(tenant, put(RISKS + "/" + risk), jwtOf(admin), withVersion(riskBody("Second", asset), 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(1));

        mockMvc.perform(in(tenant, put(RISKS + "/" + risk), jwtOf(admin), withVersion(riskBody("Stale", asset), 0)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_033"))
                .andExpect(jsonPath("$.error.errorValues.riskId").value(risk))
                .andExpect(jsonPath("$.error.errorValues.version").value(1));
        assertThat(count("SELECT count(*) FROM kazan.compliance_risks WHERE id = ?::uuid AND title = 'Second'", risk))
                .isEqualTo(1);

        mockMvc.perform(in(tenant, put(RISKS + "/" + risk), jwtOf(admin), withVersion(riskBody("Third", asset), 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Third"))
                .andExpect(jsonPath("$.data.version").value(2));
    }

    /**
     * Purpose:
     * Pins that a risk asset replace based on version 0 after another replace answers 409 KAZ_STA_033 with
     * version 1 and keeps the stored link, and that a replace based on version 1 answers 200 with version 2.
     *
     * Bigger picture:
     * The risk owns its join rows, so a link change is a write of the risk and is guarded like an edit.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if a request cannot be performed or its body read
     */
    @Test
    void setRiskAssets_staleVersionIs409WithTheStoredVersion_currentVersionIs200AndBumpsIt() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        String first = createAsset(tenant, "AKS");
        String second = createAsset(tenant, "Laptop");
        String risk = createRisk(tenant, "Leak", first);
        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/assets"), jwtOf(admin),
                        "{\"assetIds\":" + idArray(second) + ",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(1));

        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/assets"), jwtOf(admin),
                        "{\"assetIds\":" + idArray(first) + ",\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_033"))
                .andExpect(jsonPath("$.error.errorValues.version").value(1));
        assertThat(count("SELECT count(*) FROM kazan.compliance_risk_assets WHERE risk_id = ?::uuid "
                + "AND asset_id = ?::uuid", risk, second)).isEqualTo(1);

        mockMvc.perform(in(tenant, put(RISKS + "/" + risk + "/assets"), jwtOf(admin),
                        "{\"assetIds\":" + idArray(first) + ",\"version\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.assets[0].id").value(first))
                .andExpect(jsonPath("$.data.version").value(2));
    }

    /**
     * Purpose:
     * Pins that an evidence edit based on version 0 after another edit answers 409 KAZ_STA_034 with version 1,
     * and that an edit based on version 1 answers 200 with version 2.
     *
     * Bigger picture:
     * An evidence edit can re-point the item at another proof, so a stale edit would silently swap the proof back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if a request cannot be performed or its body read
     */
    @Test
    void updateEvidence_staleVersionIs409WithTheStoredVersion_currentVersionIs200AndBumpsIt() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        String evidence = createFileEvidence(tenant);
        String path = EVIDENCE + "/" + evidence;
        mockMvc.perform(in(tenant, put(path), jwtOf(admin), evidenceEdit("Second", 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(1));

        mockMvc.perform(in(tenant, put(path), jwtOf(admin), evidenceEdit("Stale", 0)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_034"))
                .andExpect(jsonPath("$.error.errorValues.evidenceId").value(evidence))
                .andExpect(jsonPath("$.error.errorValues.version").value(1));

        mockMvc.perform(in(tenant, put(path), jwtOf(admin), evidenceEdit("Third", 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.title").value("Third"))
                .andExpect(jsonPath("$.data.version").value(2));
        assertThat(count("SELECT count(*) FROM kazan.compliance_evidence WHERE id = ?::uuid AND title = 'Third'",
                evidence)).isEqualTo(1);
    }

    /**
     * Purpose:
     * Pins that an evidence control replace based on version 0 after another replace answers 409 KAZ_STA_034
     * with version 1 and keeps the stored link, and that a replace based on version 1 answers 200 with version 2.
     *
     * Bigger picture:
     * The evidence owns its control links, so a link change is a write of the evidence and is guarded like an edit.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if a request cannot be performed or its body read
     */
    @Test
    void setEvidenceControls_staleVersionIs409WithTheStoredVersion_currentVersionIs200AndBumpsIt() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        String evidence = createFileEvidence(tenant);
        String first = createControl(tenant, "Backups");
        String second = createControl(tenant, "Logging");
        String path = EVIDENCE + "/" + evidence + "/controls";
        mockMvc.perform(in(tenant, put(path), jwtOf(admin), "{\"controlIds\":" + idArray(first) + ",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.version").value(1));

        mockMvc.perform(in(tenant, put(path), jwtOf(admin), "{\"controlIds\":" + idArray(second) + ",\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_034"))
                .andExpect(jsonPath("$.error.errorValues.version").value(1));
        assertThat(count("SELECT count(*) FROM kazan.compliance_evidence_controls WHERE evidence_id = ?::uuid "
                + "AND control_id = ?::uuid", evidence, first)).isEqualTo(1);

        mockMvc.perform(in(tenant, put(path), jwtOf(admin), "{\"controlIds\":" + idArray(second) + ",\"version\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.controls[0].id").value(second))
                .andExpect(jsonPath("$.data.version").value(2));
    }

    /**
     * Purpose:
     * Pins that a control asset replace based on version 0 after another replace answers 409 KAZ_STA_031 with
     * version 1 and keeps the stored link, and that a replace based on version 1 answers 200 and stores version 2.
     *
     * Bigger picture:
     * The control owns its asset links, so a link change is a write of the control and shares its version with
     * the control edits. The replace answers the linked assets, so the bump is read from the control row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if a request cannot be performed or its body read
     */
    @Test
    void setControlAssets_staleVersionIs409WithTheStoredVersion_currentVersionIs200AndBumpsIt() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        String first = createAsset(tenant, "AKS");
        String second = createAsset(tenant, "Laptop");
        String control = createControl(tenant, "Backups");
        String path = CONTROLS + "/" + control + "/assets";
        mockMvc.perform(in(tenant, put(path), jwtOf(admin), "{\"assetIds\":" + idArray(first) + ",\"version\":0}"))
                .andExpect(status().isOk());
        assertThat(controlVersion(control)).isEqualTo(1);

        mockMvc.perform(in(tenant, put(path), jwtOf(admin), "{\"assetIds\":" + idArray(second) + ",\"version\":0}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_031"))
                .andExpect(jsonPath("$.error.errorValues.controlId").value(control))
                .andExpect(jsonPath("$.error.errorValues.version").value(1));
        assertThat(count("SELECT count(*) FROM kazan.compliance_control_assets WHERE control_id = ?::uuid "
                + "AND asset_id = ?::uuid", control, first)).isEqualTo(1);

        mockMvc.perform(in(tenant, put(path), jwtOf(admin), "{\"assetIds\":" + idArray(second) + ",\"version\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(second));
        assertThat(controlVersion(control)).isEqualTo(2);
    }
}
