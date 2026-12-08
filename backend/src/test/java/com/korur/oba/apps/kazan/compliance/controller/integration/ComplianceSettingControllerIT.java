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
 * Purpose:
 * Pins the compliance settings endpoints: the default prefixes without a row, a prefix save that creates the row
 * for the admin, members read but only admins write, the shape check of every prefix (422 and no row), a null risk,
 * asset or evidence prefix that keeps the saved one, the new prefixes on the keys of new items, and the separation of
 * organizations.
 *
 * Bigger picture:
 * The prefixes shape the keys an organization cites in its ISMS records and audits, so they are an admin
 * decision, read by everyone, and never leak between tenants.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-11-29
 * @updated 2026-12-06
 */
class ComplianceSettingControllerIT extends AbstractTenantIT {

    // Endpoint of the compliance settings.
    private static final String SETTINGS = "/kazan/compliance/settings";

    /**
     * Purpose:
     * Builds a settings request that sets only the control key prefix.
     *
     * Bigger picture:
     * The control prefix is the one required field, so most tests send it alone.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @param prefix the control key prefix
     * @return the JSON body
     */
    private static String prefixBody(String prefix) {
        return "{\"controlKeyPrefix\":\"" + prefix + "\"}";
    }

    /**
     * Purpose:
     * Builds a settings request with all four prefixes; a null risk, asset or evidence prefix is sent as JSON null.
     *
     * Bigger picture:
     * A null optional prefix keeps the saved one, so the tests need to send null explicitly.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @param control the control key prefix
     * @param risk the risk key prefix, or null
     * @param asset the asset key prefix, or null
     * @param evidence the evidence key prefix, or null
     * @return the JSON body
     */
    private static String allPrefixes(String control, String risk, String asset, String evidence) {
        return "{\"controlKeyPrefix\":\"%s\",\"riskKeyPrefix\":%s,\"assetKeyPrefix\":%s,\"evidenceKeyPrefix\":%s}"
                .formatted(control, quoted(risk), quoted(asset), quoted(evidence));
    }

    /**
     * Purpose:
     * Renders a value as a JSON string, or JSON null for null.
     *
     * Bigger picture:
     * The optional prefixes are written into the body by hand.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @param value the value, or null
     * @return the JSON value
     */
    private static String quoted(String value) {
        if (value == null) {
            return "null";
        }
        return "\"" + value + "\"";
    }

    /**
     * Purpose:
     * Counts the settings rows of the organization.
     *
     * Bigger picture:
     * Reads and refused writes must not create a row, so the tests count it in the database.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @param tenant the organization and its members
     * @return the number of settings rows
     */
    private long rowCount(Tenant tenant) {
        return count("SELECT count(*) FROM kazan.compliance_settings WHERE organization_id = ?",
                tenant.organization().getId());
    }

    /**
     * Purpose:
     * Pins that a member reads KCTL without a row, that the counter is not exposed, and that the read writes no row.
     *
     * Bigger picture:
     * An organization that never opened the settings still gets the default prefix, and a read stays a read.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void getSettings_noRow_answersTheDefaultPrefixAndWritesNoRow() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, get(SETTINGS), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.controlKeyPrefix").value("KCTL"))
                .andExpect(jsonPath("$.data.controlKeyCounter").doesNotExist());

        assertThat(rowCount(tenant)).isZero();
    }

    /**
     * Purpose:
     * Pins that the first save creates the row with the prefix, counter 0 and the admin as creator and editor,
     * and that a member reads the new prefix back.
     *
     * Bigger picture:
     * The settings record who decided the prefixes, which the ISMS keeps as part of its records.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that a second save by the owner changes the prefix, keeps the admin as creator and records the owner
     * as editor.
     *
     * Bigger picture:
     * The row keeps who created it and who changed it last, not only the last writer.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that a member reads the settings but gets 403 ORG_SEC_003 on a save, and that no row is written.
     *
     * Bigger picture:
     * The prefixes are an admin decision, while every member needs them to read keys.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void member_readsButCannotChangeThePrefix() throws Exception {
        Tenant tenant = newTenant();
        User member = tenant.member().getUser();

        mockMvc.perform(in(tenant, get(SETTINGS), jwtOf(member), null)).andExpect(status().isOk());
        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(member), prefixBody("ABC")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));

        assertThat(rowCount(tenant)).isZero();
    }

    /**
     * Purpose:
     * Pins that a guest gets 403 ORG_SEC_003 on both the read and the save.
     *
     * Bigger picture:
     * Guests are outside the compliance work of the organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void guest_canNeitherReadNorChangeThePrefix() throws Exception {
        Tenant tenant = newTenant();
        User guest = createActiveMember(tenant.organization(), tenant.domain(), OrganizationMemberRole.GUEST).getUser();

        mockMvc.perform(in(tenant, get(SETTINGS), jwtOf(guest), null))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(guest), prefixBody("ABC")))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
    }

    /**
     * Purpose:
     * Pins that a control prefix that is not an upper-case letter followed by 1 to 9 upper-case letters or digits
     * answers 422 GEN_VAL_001 and writes no row.
     *
     * Bigger picture:
     * Keys must stay short, readable and safe to parse, so the prefix shape is enforced.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @param prefix the prefix of the wrong shape
     * @throws Exception if the request cannot be performed
     */
    @ParameterizedTest
    @ValueSource(strings = {"ab", "K", "KCTL-X", "1AB", "ABCDEFGHIJK", "kctl", "K E", ""})
    void putSettings_prefixOfTheWrongShape_answers422AndSavesNothing(String prefix) throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(tenant.admin().getUser()), prefixBody(prefix)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));

        assertThat(rowCount(tenant)).isZero();
    }

    /**
     * Purpose:
     * Pins that a save without a control prefix, or with null, answers 422.
     *
     * Bigger picture:
     * The control prefix is required, unlike the other three, which keep the saved value when null.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void putSettings_missingPrefix_answers422() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(tenant.admin().getUser()), "{}"))
                .andExpect(status().isUnprocessableEntity());
        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(tenant.admin().getUser()),
                "{\"controlKeyPrefix\":null}")).andExpect(status().isUnprocessableEntity());
    }

    /**
     * Purpose:
     * Pins that prefixes at the edges of the allowed shape are saved and answered back.
     *
     * Bigger picture:
     * The shape check must not refuse valid prefixes such as a two-character or a ten-character one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @param prefix the prefix of the right shape
     * @throws Exception if the request cannot be performed
     */
    @ParameterizedTest
    @ValueSource(strings = {"AB", "A1", "KCTL", "A123456789"})
    void putSettings_prefixOfTheRightShape_isSaved(String prefix) throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(tenant.admin().getUser()), prefixBody(prefix)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.controlKeyPrefix").value(prefix));
    }

    /**
     * Purpose:
     * Pins that one organization reads the default prefix while another has saved its own, and that its own
     * save leaves the other organization's prefix unchanged.
     *
     * Bigger picture:
     * Each organization keeps its own settings row, so keys never take another tenant's prefix.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that saving a control prefix leaves the vulnerability key prefix at KVE.
     *
     * Bigger picture:
     * Controls and vulnerabilities are numbered in separate settings, so one prefix never renames the other keys.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void controlKeyPrefix_isSeparateFromTheVulnerabilityKeyPrefix() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(tenant.admin().getUser()), prefixBody("ISMS")))
                .andExpect(status().isOk());

        mockMvc.perform(in(tenant, get("/kazan/vulnerability-settings"), jwtOf(tenant.member().getUser()), null))
                .andExpect(jsonPath("$.data.vulnerabilityKeyPrefix").value("KVE"));
    }

    /**
     * Purpose:
     * Pins that without a row the risk, asset and evidence prefixes read KRSK, KAST and KEVD.
     *
     * Bigger picture:
     * Every register has a default prefix, so keys are readable before anyone opens the settings.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void getSettings_noRow_answersTheDefaultRiskAssetAndEvidencePrefixes() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, get(SETTINGS), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.riskKeyPrefix").value("KRSK"))
                .andExpect(jsonPath("$.data.assetKeyPrefix").value("KAST"))
                .andExpect(jsonPath("$.data.evidenceKeyPrefix").value("KEVD"));
    }

    /**
     * Purpose:
     * Pins that all four prefixes are saved, that a later save with a null risk and evidence prefix keeps the
     * saved ones while the asset prefix changes, and that a member reads the result back.
     *
     * Bigger picture:
     * Clients that know only some prefixes must be able to save without resetting the others.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that a risk, asset or evidence prefix of the wrong shape answers 422 and writes no row.
     *
     * Bigger picture:
     * The optional prefixes shape keys too, so they follow the same shape as the control prefix.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @param prefix the prefix of the wrong shape
     * @throws Exception if the request cannot be performed
     */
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

    /**
     * Purpose:
     * Pins that after the prefixes change to RISK, AST and EVD the next asset, risk and evidence take AST-01,
     * RISK-01 and EVD-01.
     *
     * Bigger picture:
     * New items are keyed with the prefix in force when they are created.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-11-29
     * @updated 2026-12-06
     * @throws Exception if the request cannot be performed
     */
    @Test
    void putSettings_newPrefixes_shapeTheKeysOfNewRisksAssetsAndEvidence() throws Exception {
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

    /**
     * Purpose:
     * Pins that a read with no saved row answers the default policy prefix KPOL and writes no row.
     *
     * Bigger picture:
     * Policy keys are claimed before an admin ever opens the settings, so the default must show.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @throws Exception if the request cannot be performed
     */
    @Test
    void getSettings_noRow_answersTheDefaultPolicyPrefix() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, get(SETTINGS), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.policyKeyPrefix").value("KPOL"));

        assertThat(rowCount(tenant)).isZero();
    }

    /**
     * Purpose:
     * Pins the policy prefix round trip: a save with it stores and answers it, a later save without it keeps it
     * while another prefix changes, and a member reads it back.
     *
     * Bigger picture:
     * A client that does not know the policy prefix must be able to save the others without resetting it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @throws Exception if the request cannot be performed
     */
    @Test
    void putSettings_policyPrefix_isSavedAndAMissingOneKeepsTheSavedOne() throws Exception {
        Tenant tenant = newTenant();
        User admin = tenant.admin().getUser();
        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(admin),
                        "{\"controlKeyPrefix\":\"ISMS\",\"policyKeyPrefix\":\"POLX\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.policyKeyPrefix").value("POLX"));

        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(admin), allPrefixes("ISMS", null, "HW", null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.assetKeyPrefix").value("HW"))
                .andExpect(jsonPath("$.data.policyKeyPrefix").value("POLX"));

        mockMvc.perform(in(tenant, get(SETTINGS), jwtOf(tenant.member().getUser()), null))
                .andExpect(jsonPath("$.data.policyKeyPrefix").value("POLX"));
        assertThat(count("SELECT count(*) FROM kazan.compliance_settings WHERE organization_id = ? "
                + "AND policy_key_prefix = 'POLX'", tenant.organization().getId())).isEqualTo(1);
    }

    /**
     * Purpose:
     * Pins that a first save without a policy prefix leaves the default KPOL in the row.
     *
     * Bigger picture:
     * The policy prefix is optional on the request, so an older client's save must not blank or reset it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @throws Exception if the request cannot be performed
     */
    @Test
    void putSettings_withoutPolicyPrefix_leavesTheDefault() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(tenant.admin().getUser()), prefixBody("ISMS")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.controlKeyPrefix").value("ISMS"))
                .andExpect(jsonPath("$.data.policyKeyPrefix").value("KPOL"));
    }

    /**
     * Purpose:
     * Pins that a policy prefix of the wrong shape answers 422 and saves nothing.
     *
     * Bigger picture:
     * The policy prefix shapes every policy key, so it follows the shape of the other prefixes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param prefix the prefix of the wrong shape
     * @throws Exception if the request cannot be performed
     */
    @ParameterizedTest
    @ValueSource(strings = {"ab", "K", "P-1", "1AB", "ABCDEFGHIJK"})
    void putSettings_policyPrefixOfTheWrongShape_answers422AndSavesNothing(String prefix) throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(tenant.admin().getUser()),
                        "{\"controlKeyPrefix\":\"ISMS\",\"policyKeyPrefix\":\"" + prefix + "\"}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));

        assertThat(rowCount(tenant)).isZero();
    }
}
