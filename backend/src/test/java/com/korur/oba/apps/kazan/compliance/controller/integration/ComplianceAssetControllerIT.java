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
 * The asset endpoints against the migrated database: a create takes the next number
 * with the asset prefix in force, an update keeps the status when none is given, the
 * retirement reason follows the status, the control links of an asset are replaced,
 * a delete refuses while risks link to the asset and otherwise takes the control
 * links with it, and only admins write.
 */
class ComplianceAssetControllerIT extends AbstractComplianceRegisterIT {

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

    @Test
    void createAsset_afterAPrefixChange_usesTheNewPrefixAndKeepsCounting() throws Exception {
        Tenant tenant = newTenant();
        createAsset(tenant, "first");
        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(tenant.admin().getUser()),
                "{\"controlKeyPrefix\":\"KCTL\",\"assetKeyPrefix\":\"AST\"}")).andExpect(status().isOk());

        postAsAdmin(tenant, ASSETS, assetBody("second", null, null))
                .andExpect(jsonPath("$.data.key").value("AST-02"));
    }

    @Test
    void createAsset_retiredWithoutReason_answers422AndTakesNoNumber() throws Exception {
        Tenant tenant = newTenant();

        postAsAdmin(tenant, ASSETS, assetBody("old", "RETIRED", null))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_073"));

        postAsAdmin(tenant, ASSETS, assetBody("new", null, null)).andExpect(jsonPath("$.data.key").value("KAST-01"));
    }

    @Test
    void createAsset_member_isForbidden() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, post(ASSETS),
                        jwtOf(tenant.member().getUser()), assetBody("x", null, null)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
    }

    @Test
    void updateAsset_noStatus_keepsTheStatusAndKey() throws Exception {
        Tenant tenant = newTenant();
        String id = createAsset(tenant, "AKS");
        mockMvc.perform(in(tenant, put(ASSETS + "/" + id), jwtOf(tenant.admin().getUser()),
                assetBody("AKS", "RETIRED", "Replaced"))).andExpect(status().isOk());

        mockMvc.perform(in(tenant, put(ASSETS + "/" + id), jwtOf(tenant.admin().getUser()),
                        assetBody("AKS cluster", null, "Replaced by AKS 2")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value("KAST-01"))
                .andExpect(jsonPath("$.data.name").value("AKS cluster"))
                .andExpect(jsonPath("$.data.status").value("RETIRED"))
                .andExpect(jsonPath("$.data.retirementReason").value("Replaced by AKS 2"));
    }

    @Test
    void listAssets_keyFilter_findsTheOneAssetAndCarriesItsRisksAndControls() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");
        createAsset(tenant, "Laptop");
        createRisk(tenant, "Leak", asset);
        String control = createControl(tenant, "Backups");
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + control + "/assets"), jwtOf(tenant.admin().getUser()),
                        "{\"assetIds\":" + idArray(asset) + "}"))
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

    @Test
    void setControlAssets_emptyList_unlinksEveryAsset() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");
        String control = createControl(tenant, "Backups");
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + control + "/assets"), jwtOf(tenant.admin().getUser()),
                "{\"assetIds\":" + idArray(asset) + "}")).andExpect(status().isOk());

        mockMvc.perform(in(tenant, put(CONTROLS + "/" + control + "/assets"), jwtOf(tenant.admin().getUser()),
                "{\"assetIds\":[]}")).andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));

        assertThat(count("SELECT count(*) FROM kazan.compliance_control_assets WHERE control_id = ?::uuid",
                control)).isZero();
    }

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

    @Test
    void deleteAsset_noRisk_removesItWithItsControlLinks() throws Exception {
        Tenant tenant = newTenant();
        String asset = createAsset(tenant, "AKS");
        String control = createControl(tenant, "Backups");
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + control + "/assets"), jwtOf(tenant.admin().getUser()),
                "{\"assetIds\":" + idArray(asset) + "}")).andExpect(status().isOk());

        mockMvc.perform(in(tenant, delete(ASSETS + "/" + asset), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        assertThat(count("SELECT count(*) FROM kazan.compliance_assets WHERE id = ?::uuid", asset)).isZero();
        assertThat(count("SELECT count(*) FROM kazan.compliance_control_assets WHERE asset_id = ?::uuid", asset))
                .isZero();
    }

    @Test
    void deleteAsset_unknownId_answers404() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, delete(ASSETS + "/" + UUID.randomUUID()), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_027"));
    }
}
