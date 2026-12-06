package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.UUID;

/**
 * Purpose:
 * Pins the asset endpoints against the migrated database: a create takes the next number with the asset
 * prefix in force, an update keeps the status when none is given, the retirement reason follows the status, the
 * control links of an asset are replaced, a delete refuses while risks link to the asset and otherwise takes the
 * control links with it, and only admins write.
 *
 * Bigger picture:
 * Assets are what the ISO/IEC 27001 risk assessment is about: risks sit on them and controls protect them, so
 * their keys must stay stable for audits and no asset may vanish from under a risk.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
class ComplianceAssetControllerIT extends AbstractComplianceRegisterIT {

    /**
     * Purpose:
     * Pins that the first two assets take KAST-01 and KAST-02, start ACTIVE, store the stripped name, derive HIGH
     * criticality from the C/I/A levels and record the admin as the editor.
     *
     * Bigger picture:
     * Keys come from the per-organization counter with the default prefix, so an organization that never set a
     * prefix still gets readable, stable keys.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void createAsset_firstTwo_takeNumbersOneAndTwoWithTheDefaultPrefixAndStartActive() throws Exception {
        Tenant tenant = newTenant();

        postAsAdmin(tenant, ASSETS, assetBody("  AKS production  ", null, null))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.key").value("KAST-01"))
                .andExpect(jsonPath("$.data.name").value("AKS production"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.criticality").value("HIGH"))
                .andExpect(jsonPath("$.data.updatedById").value(tenant.admin().getUser().getId().toString()));
        postAsAdmin(tenant, ASSETS, assetBody("Laptop", null, null))
                .andExpect(jsonPath("$.data.key").value("KAST-02"));
    }

    /**
     * Purpose:
     * Pins that an asset created after the asset prefix changes to AST takes AST-02: the new prefix, and the counter
     * carries on from the first asset.
     *
     * Bigger picture:
     * The number never restarts, so a key once cited stays unique even when the organization renames its prefix.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void createAsset_afterAPrefixChange_usesTheNewPrefixAndKeepsCounting() throws Exception {
        Tenant tenant = newTenant();
        createAsset(tenant, "first");
        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(tenant.admin().getUser()),
                "{\"controlKeyPrefix\":\"KCTL\",\"assetKeyPrefix\":\"AST\"}")).andExpect(status().isOk());

        postAsAdmin(tenant, ASSETS, assetBody("second", null, null))
                .andExpect(jsonPath("$.data.key").value("AST-02"));
    }

    /**
     * Purpose:
     * Pins that a RETIRED asset without a retirement reason answers 422 KAZ_VAL_073, and that the next valid asset
     * still takes KAST-01.
     *
     * Bigger picture:
     * A retired asset must say why it left scope, and a refused create must not leave a gap in the numbering.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void createAsset_retiredWithoutReason_answers422AndTakesNoNumber() throws Exception {
        Tenant tenant = newTenant();

        postAsAdmin(tenant, ASSETS, assetBody("old", "RETIRED", null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_073"));

        postAsAdmin(tenant, ASSETS, assetBody("new", null, null)).andExpect(jsonPath("$.data.key").value("KAST-01"));
    }

    /**
     * Purpose:
     * Pins that a member who posts an asset gets 403 ORG_SEC_003.
     *
     * Bigger picture:
     * The asset register is part of the ISMS records, so only admins change it while members read it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void createAsset_member_isForbidden() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, post(ASSETS),
                        jwtOf(tenant.member().getUser()), assetBody("x", null, null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
    }

    /**
     * Purpose:
     * Pins that an update of a retired asset without a status keeps RETIRED and the key KAST-01, while the name and
     * the retirement reason change.
     *
     * Bigger picture:
     * A client that edits only the description fields must not bring a retired asset back into scope by accident.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void updateAsset_noStatus_keepsTheStatusAndKey() throws Exception {
        Tenant tenant = newTenant();
        String id = createAsset(tenant, "AKS");
        long retired = versionIn(mockMvc.perform(in(tenant, put(ASSETS + "/" + id), jwtOf(tenant.admin().getUser()),
                withVersion(assetBody("AKS", "RETIRED", "Replaced"), 0))));

        mockMvc.perform(in(tenant, put(ASSETS + "/" + id), jwtOf(tenant.admin().getUser()),
                        withVersion(assetBody("AKS cluster", null, "Replaced by AKS 2"), retired)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value("KAST-01"))
                .andExpect(jsonPath("$.data.name").value("AKS cluster"))
                .andExpect(jsonPath("$.data.status").value("RETIRED"))
                .andExpect(jsonPath("$.data.retirementReason").value("Replaced by AKS 2"));
    }

    /**
     * Purpose:
     * Pins that the key filter matches case ignored and returns the one asset with its linked risk (key and level)
     * and its control, and that the control asset replace answers the linked asset with its criticality.
     *
     * Bigger picture:
     * People look an asset up by the key cited in audit records, and the list must show what threatens the asset
     * and what protects it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void listAssets_keyFilter_findsTheOneAssetAndCarriesItsRisksAndControls() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");
        createAsset(tenant, "Laptop");
        createRisk(tenant, "Leak", asset);
        String control = createControl(tenant, "Backups");
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + control + "/assets"), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":" + idArray(asset) + ",\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(asset))
                .andExpect(jsonPath("$.data[0].criticality").value("HIGH"));

        mockMvc.perform(in(tenant, get(ASSETS + "?key=kast-01"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].risks[0].key").value("KRSK-01"))
                .andExpect(jsonPath("$.data[0].risks[0].level").value("HIGH"))
                .andExpect(jsonPath("$.data[0].controls[0].id").value(control));
    }

    /**
     * Purpose:
     * Pins that replacing the assets of a control with an empty list answers an empty list and leaves no link row.
     *
     * Bigger picture:
     * A replace sets the full list, so an empty list is how a client says the control protects no asset any more.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void setControlAssets_emptyList_unlinksEveryAsset() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");
        String control = createControl(tenant, "Backups");
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + control + "/assets"), jwtOf(tenant.admin().getUser()),
                "{\"assetIds\":" + idArray(asset) + ",\"version\":0}")).andExpect(status().isOk());

        mockMvc.perform(in(tenant, put(CONTROLS + "/" + control + "/assets"), jwtOf(tenant.admin().getUser()),
                "{\"assetIds\":[],\"version\":" + controlVersion(control) + "}")).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));

        assertThat(count("SELECT count(*) FROM kazan.compliance_control_assets WHERE control_id = ?::uuid",
                control)).isZero();
    }

    /**
     * Purpose:
     * Pins that deleting an asset a risk is on answers 409 KAZ_STA_026 naming the risk key, and keeps the asset row.
     *
     * Bigger picture:
     * Every risk must stay on at least one asset, so the delete is refused and the caller learns which risks to
     * move first.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void deleteAsset_risksLinkToIt_answers409NamingThemAndKeepsTheAsset() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");
        createRisk(tenant, "Leak", asset);

        mockMvc.perform(in(tenant, delete(ASSETS + "/" + asset), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_026"))
                .andExpect(jsonPath("$.error.errorValues.riskKeys[0]").value("KRSK-01"));

        assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid", asset)).isEqualTo(1);
    }

    /**
     * Purpose:
     * Pins that deleting an asset without risks removes its row and its control links.
     *
     * Bigger picture:
     * Assets are hard deleted, so no link may be left pointing at a row that is gone.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void deleteAsset_noRisk_removesItWithItsControlLinks() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");
        String control = createControl(tenant, "Backups");
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + control + "/assets"), jwtOf(tenant.admin().getUser()),
                "{\"assetIds\":" + idArray(asset) + ",\"version\":0}")).andExpect(status().isOk());

        mockMvc.perform(in(tenant, delete(ASSETS + "/" + asset), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid", asset)).isZero();
        assertThat(count("SELECT count(*) FROM kazan.compliance_control_assets WHERE asset_id = ?::uuid", asset))
                .isZero();
    }

    /**
     * Purpose:
     * Pins that deleting an unknown asset ID answers 404 KAZ_NOT_027.
     *
     * Bigger picture:
     * A wrong ID must be reported as not found rather than treated as a successful delete.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void deleteAsset_unknownId_answers404() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, delete(ASSETS + "/" + UUID.randomUUID()), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_027"));
    }
}
