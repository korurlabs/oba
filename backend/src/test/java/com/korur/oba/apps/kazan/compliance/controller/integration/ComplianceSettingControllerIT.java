package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;

/**
 * The compliance settings endpoints: the default prefix without a row, a prefix save that creates the row
 * for the admin, members read but only admins write, the shape check of the prefix (422 and no row), and the
 * separation of organizations.
 */
class ComplianceSettingControllerIT extends AbstractTenantIT {

    private static final String SETTINGS = "/kazan/compliance/settings";

    private static String prefixBody(String prefix) {
        return "{\"controlKeyPrefix\":\"" + prefix + "\"}";
    }

    private static String allPrefixes(String control, String risk, String asset, String evidence) {
        return "{\"controlKeyPrefix\":\"%s\",\"riskKeyPrefix\":%s,\"assetKeyPrefix\":%s,\"evidenceKeyPrefix\":%s}"
                .formatted(control, quoted(risk), quoted(asset), quoted(evidence));
    }

    private static String quoted(String value) {
        if (value == null) {
            return "null";
        }
        return "\"" + value + "\"";
    }

    private long rowCount(Tenant tenant) {
        return count("SELECT count(*) FROM kazan.compliance_settings WHERE organization_id = ?",
                tenant.organization().getId());
    }

    @Test
    void getSettings_noRow_answersTheDefaultPrefixAndWritesNoRow() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, get(SETTINGS), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.controlKeyPrefix").value("KCTL"))
                .andExpect(jsonPath("$.data.controlKeyCounter").doesNotExist());

        assertThat(rowCount(tenant)).isZero();
    }

    @Test
    void putSettings_noRow_createsTheRowForTheAdminAndReadsBack() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();

        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(admin), prefixBody("ISMS")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.controlKeyPrefix").value("ISMS"));

        mockMvc.perform(in(tenant, get(SETTINGS), jwtOf(tenant.member().getUser()), null))
                .andExpect(jsonPath("$.data.controlKeyPrefix").value("ISMS"));
        assertThat(count("SELECT count(*) FROM kazan.compliance_settings WHERE organization_id = ? "
                + "AND control_key_prefix = 'ISMS' AND control_key_counter = 0 AND created_by = ? AND updated_by = ?",
                tenant.organization().getId(), admin.getId(), admin.getId())).isEqualTo(1);
    }

    @Test
    void putSettings_secondSaveByAnotherAdmin_keepsTheCreatorAndRecordsTheEditor() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        User owner = tenant.owner().getUser();
        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(admin), prefixBody("ISMS"))).andExpect(status().isOk());

        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(owner), prefixBody("ABC")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.controlKeyPrefix").value("ABC"));

        assertThat(count("SELECT count(*) FROM kazan.compliance_settings WHERE organization_id = ? "
                + "AND control_key_prefix = 'ABC' AND created_by = ? AND updated_by = ?",
                tenant.organization().getId(), admin.getId(), owner.getId())).isEqualTo(1);
    }

    @Test
    void member_readsButCannotChangeThePrefix() throws Exception {
        Tenant tenant = newTenant();
        User member = tenant.member().getUser();

        mockMvc.perform(in(tenant, get(SETTINGS), jwtOf(member), null)).andExpect(status().isOk());
        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(member), prefixBody("ABC")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));

        assertThat(rowCount(tenant)).isZero();
    }

    @Test
    void guest_canNeitherReadNorChangeThePrefix() throws Exception {
        Tenant tenant = newTenant();
        User guest = createActiveMember(tenant.organization(), tenant.domain(), OrganizationMemberRole.GUEST).getUser();

        mockMvc.perform(in(tenant, get(SETTINGS), jwtOf(guest), null))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(guest), prefixBody("ABC")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "K", "KCTL-X", "1AB", "ABCDEFGHIJK", "kctl", "K E", ""})
    void putSettings_prefixOfTheWrongShape_answers422AndSavesNothing(String prefix) throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(tenant.admin().getUser()), prefixBody(prefix)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));

        assertThat(rowCount(tenant)).isZero();
    }

    @Test
    void putSettings_missingPrefix_answers422() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(tenant.admin().getUser()), "{}"))
                .andExpect(status().isUnprocessableEntity());
        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(tenant.admin().getUser()),
                "{\"controlKeyPrefix\":null}")).andExpect(status().isUnprocessableEntity());
    }

    @ParameterizedTest
    @ValueSource(strings = {"AB", "A1", "KCTL", "A123456789"})
    void putSettings_prefixOfTheRightShape_isSaved(String prefix) throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(tenant.admin().getUser()), prefixBody(prefix)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.controlKeyPrefix").value(prefix));
    }

    @Test
    void settings_ofAnotherOrganization_areNeverReadOrChanged() throws Exception {
        Tenant tenantA = newTenant();
        Tenant tenantB = newTenant();
        mockMvc.perform(in(tenantA, put(SETTINGS), jwtOf(tenantA.admin().getUser()), prefixBody("AAA")))
                .andExpect(status().isOk());

        mockMvc.perform(in(tenantB, get(SETTINGS), jwtOf(tenantB.member().getUser()), null))
                .andExpect(jsonPath("$.data.controlKeyPrefix").value("KCTL"));
        mockMvc.perform(in(tenantB, put(SETTINGS), jwtOf(tenantB.admin().getUser()), prefixBody("BBB")))
                .andExpect(status().isOk());

        mockMvc.perform(in(tenantA, get(SETTINGS), jwtOf(tenantA.member().getUser()), null))
                .andExpect(jsonPath("$.data.controlKeyPrefix").value("AAA"));
    }

    @Test
    void controlKeyPrefix_isSeparateFromTheVulnerabilityKeyPrefix() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(tenant.admin().getUser()), prefixBody("ISMS")))
                .andExpect(status().isOk());

        mockMvc.perform(in(tenant, get("/kazan/vulnerability-settings"), jwtOf(tenant.member().getUser()), null))
                .andExpect(jsonPath("$.data.vulnerabilityKeyPrefix").value("KVE"));
    }

    @Test
    void getSettings_noRow_answersTheDefaultRiskAssetAndEvidencePrefixes() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, get(SETTINGS), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.riskKeyPrefix").value("KRSK"))
                .andExpect(jsonPath("$.data.assetKeyPrefix").value("KAST"))
                .andExpect(jsonPath("$.data.evidenceKeyPrefix").value("KEVD"));
    }

    @Test
    void putSettings_allPrefixes_areSavedAndANullPrefixKeepsTheSavedOne() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(admin), allPrefixes("ISMS", "RISK", "AST", "EVD")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.riskKeyPrefix").value("RISK"))
                .andExpect(jsonPath("$.data.assetKeyPrefix").value("AST"))
                .andExpect(jsonPath("$.data.evidenceKeyPrefix").value("EVD"));

        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(admin), allPrefixes("ISMS", null, "HW", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.riskKeyPrefix").value("RISK"))
                .andExpect(jsonPath("$.data.assetKeyPrefix").value("HW"))
                .andExpect(jsonPath("$.data.evidenceKeyPrefix").value("EVD"));

        mockMvc.perform(in(tenant, get(SETTINGS), jwtOf(tenant.member().getUser()), null))
                .andExpect(jsonPath("$.data.riskKeyPrefix").value("RISK"))
                .andExpect(jsonPath("$.data.assetKeyPrefix").value("HW"))
                .andExpect(jsonPath("$.data.evidenceKeyPrefix").value("EVD"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ab", "K", "R-1", "1AB", "ABCDEFGHIJK"})
    void putSettings_riskAssetOrEvidencePrefixOfTheWrongShape_answers422AndSavesNothing(String prefix)
            throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();

        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(admin), allPrefixes("ISMS", prefix, null, null)))
                .andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(admin), allPrefixes("ISMS", null, prefix, null)))
                .andExpect(status().isUnprocessableEntity());
        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(admin), allPrefixes("ISMS", null, null, prefix)))
                .andExpect(status().isUnprocessableEntity());

        assertThat(rowCount(tenant)).isZero();
    }

    @Test
    void newPrefixes_shapeTheKeysOfNewRisksAssetsAndEvidence() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(admin), allPrefixes("ISMS", "RISK", "AST", "EVD")))
                .andExpect(status().isOk());

        MvcResult asset = mockMvc.perform(in(tenant, post("/kazan/compliance/assets"), jwtOf(admin),
                        "{\"name\":\"AKS\",\"category\":\"INFRASTRUCTURE\",\"ownerRole\":\"Lead Engineer\","
                                + "\"confidentiality\":\"HIGH\",\"integrity\":\"HIGH\",\"availability\":\"LOW\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.key").value("AST-01")).andReturn();
        mockMvc.perform(in(tenant, post("/kazan/compliance/risks"), jwtOf(admin),
                        ("{\"title\":\"Leak\",\"ownerRole\":\"CISO\",\"likelihood\":2,\"impact\":2,"
                                + "\"treatment\":\"REDUCTION\",\"status\":\"OPEN\",\"approval\":\"DRAFT\","
                                + "\"assetIds\":[\"%s\"]}").formatted(read(asset, "$.data.id"))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.key").value("RISK-01"));
        mockMvc.perform(in(tenant, post("/kazan/compliance/evidence"), jwtOf(admin),
                        "{\"title\":\"Audit\",\"type\":\"FILE\",\"collectedAt\":\"2026-12-01\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.key").value("EVD-01"));
    }
}
