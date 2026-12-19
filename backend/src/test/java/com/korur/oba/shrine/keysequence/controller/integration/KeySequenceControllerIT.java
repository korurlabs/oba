package com.korur.oba.shrine.keysequence.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Pins the key prefix endpoints of an organization end to end: the defaults for all eight kinds in enum order, saving
 * several prefixes in one call, the role gate, the refusals and that a saved prefix reaches the next created key.
 *
 * Bigger picture:
 * Keys such as KCTL-01 are cited in audits, so an admin must be able to set the prefix of each kind, a member must
 * only read it, a refused update must save nothing and a prefix change must apply to new keys only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@DisplayName("Key sequence endpoints")
class KeySequenceControllerIT extends AbstractTenantIT {

    private static final String CONTROLS = "/kazan/compliance/controls";
    private static final String POLICIES = "/kazan/compliance/policies";

    private static String path(Tenant tenant) {
        return "/organizations/" + tenant.id() + "/key-sequences";
    }

    private static String body(String... kindAndPrefixPairs) {
        StringBuilder entries = new StringBuilder();
        for (int i = 0; i + 1 < kindAndPrefixPairs.length; i += 2) {
            if (i > 0) {
                entries.append(',');
            }
            entries.append("{\"kind\":\"").append(kindAndPrefixPairs[i]).append("\",\"prefix\":\"")
                    .append(kindAndPrefixPairs[i + 1]).append("\"}");
        }
        return "{\"prefixes\":[" + entries + "]}";
    }

    private ResultActions getAs(Tenant tenant, User caller) throws Exception {
        return mockMvc.perform(in(tenant, get(path(tenant)), jwtOf(caller), null));
    }

    private ResultActions putAs(Tenant tenant, User caller, String json) throws Exception {
        return mockMvc.perform(in(tenant, put(path(tenant)), jwtOf(caller), json));
    }

    private long savedRows(Tenant tenant) {
        Long rows = jdbcTemplate.queryForObject("SELECT count(*) FROM shrine.key_sequences WHERE organization_id = ?",
                Long.class, tenant.organization().getId());
        if (rows == null) {
            return 0;
        }
        return rows;
    }

    private void assertAllDefaults(ResultActions result) throws Exception {
        result.andExpect(jsonPath("$.data.length()").value(8))
                .andExpect(jsonPath("$.data[0].kind").value("CONTROL"))
                .andExpect(jsonPath("$.data[0].prefix").value("KCTL"))
                .andExpect(jsonPath("$.data[1].kind").value("ASSET"))
                .andExpect(jsonPath("$.data[1].prefix").value("KAST"))
                .andExpect(jsonPath("$.data[2].kind").value("RISK"))
                .andExpect(jsonPath("$.data[2].prefix").value("KRSK"))
                .andExpect(jsonPath("$.data[3].kind").value("EVIDENCE"))
                .andExpect(jsonPath("$.data[3].prefix").value("KEVD"))
                .andExpect(jsonPath("$.data[4].kind").value("POLICY"))
                .andExpect(jsonPath("$.data[4].prefix").value("KPOL"))
                .andExpect(jsonPath("$.data[5].kind").value("VULNERABILITY"))
                .andExpect(jsonPath("$.data[5].prefix").value("KVE"))
                .andExpect(jsonPath("$.data[6].kind").value("RUNBOOK"))
                .andExpect(jsonPath("$.data[6].prefix").value("KRBK"))
                .andExpect(jsonPath("$.data[7].kind").value("PLAYBOOK"))
                .andExpect(jsonPath("$.data[7].prefix").value("KPBK"));
    }

    @Test
    @DisplayName("GET answers the default prefix of all eight kinds in enum order for an organization that saved none")
    void listPrefixes_nothingSaved_answersEveryDefaultInEnumOrder() throws Exception {
        // Arrange
        Tenant tenant = newTenant();

        // Act
        ResultActions result = getAs(tenant, tenant.member().getUser());

        // Assert
        result.andExpect(status().isOk());
        assertAllDefaults(result);
    }

    @Test
    @DisplayName("GET after a save answers the saved prefix for its kind and the defaults for the others")
    void listPrefixes_afterSave_answersSavedAndDefaults() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        putAs(tenant, tenant.admin().getUser(), body("RISK", "RSKX")).andExpect(status().isOk());

        // Act
        ResultActions result = getAs(tenant, tenant.member().getUser());

        // Assert
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].prefix").value("KCTL"))
                .andExpect(jsonPath("$.data[2].kind").value("RISK"))
                .andExpect(jsonPath("$.data[2].prefix").value("RSKX"))
                .andExpect(jsonPath("$.data[5].prefix").value("KVE"));
    }

    @Test
    @DisplayName("PUT saves several kinds in one call and answers the full list, kinds left out keep their prefix")
    void updatePrefixes_severalKinds_savesAllAndAnswersTheList() throws Exception {
        // Arrange
        Tenant tenant = newTenant();

        // Act
        ResultActions result = putAs(tenant, tenant.admin().getUser(),
                body("CONTROL", "ISMS", "POLICY", "POLX", "VULNERABILITY", "SEC"));

        // Assert
        result.andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(8))
                .andExpect(jsonPath("$.data[0].kind").value("CONTROL"))
                .andExpect(jsonPath("$.data[0].prefix").value("ISMS"))
                .andExpect(jsonPath("$.data[1].prefix").value("KAST"))
                .andExpect(jsonPath("$.data[4].prefix").value("POLX"))
                .andExpect(jsonPath("$.data[5].prefix").value("SEC"));
        assertThat(savedRows(tenant)).isEqualTo(3);
    }

    @Test
    @DisplayName("PUT as a member is refused with 403 ORG_SEC_003 and saves nothing")
    void updatePrefixes_asMember_isRefusedAndSavesNothing() throws Exception {
        // Arrange
        Tenant tenant = newTenant();

        // Act
        ResultActions result = putAs(tenant, tenant.member().getUser(), body("CONTROL", "ISMS"));

        // Assert
        result.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_003"));
        assertThat(savedRows(tenant)).isZero();
    }

    @Test
    @DisplayName("A member of another organization is refused with 403 ORG_SEC_001 on GET and on PUT")
    void nonMember_isRefusedOnBothEndpoints() throws Exception {
        // Arrange: a member of a different organization calls this organization's endpoint.
        Tenant tenant = newTenant();
        Tenant other = newTenant();
        User outsider = other.admin().getUser();

        // Act
        ResultActions read = getAs(tenant, outsider);
        ResultActions write = putAs(tenant, outsider, body("CONTROL", "ISMS"));

        // Assert
        read.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_001"));
        write.andExpect(status().isForbidden()).andExpect(jsonPath("$.error.code").value("ORG_SEC_001"));
        assertThat(savedRows(tenant)).isZero();
    }

    @Test
    @DisplayName("PUT with an empty prefix list is refused with 422 GEN_VAL_001")
    void updatePrefixes_emptyList_isRefusedWith422() throws Exception {
        // Arrange
        Tenant tenant = newTenant();

        // Act
        ResultActions result = putAs(tenant, tenant.admin().getUser(), "{\"prefixes\":[]}");

        // Assert
        result.andExpect(status().isUnprocessableEntity()).andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
    }

    @Test
    @DisplayName("PUT with a prefix that is lower case, too short, too long or starts with a digit is refused with 422 and saves nothing")
    void updatePrefixes_badPrefix_isRefusedAndSavesNothing() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        List<String> badPrefixes = List.of("isms", "A", "ABCDEFGHIJK", "1ABC", "AB-C", " ");

        for (String bad : badPrefixes) {
            // Act: a valid entry travels with the bad one, so a partial save would show.
            ResultActions result = putAs(tenant, tenant.admin().getUser(), body("POLICY", "POLX", "CONTROL", bad));

            // Assert
            result.andExpect(status().isUnprocessableEntity())
                    .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        }
        assertThat(savedRows(tenant)).isZero();
    }

    @Test
    @DisplayName("PUT with the same kind twice is refused with 422 KSQ_VAL_001 naming the kind, and nothing is saved")
    void updatePrefixes_sameKindTwice_isRefusedAndSavesNothing() throws Exception {
        // Arrange
        Tenant tenant = newTenant();

        // Act: the first entry is valid and would be saved if the update were not checked first.
        ResultActions result = putAs(tenant, tenant.admin().getUser(),
                body("POLICY", "POLX", "CONTROL", "ISMS", "CONTROL", "CTRL"));

        // Assert
        result.andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KSQ_VAL_001"));
        assertThat(savedRows(tenant)).isZero();
    }

    @Test
    @DisplayName("PUT with an unknown kind is refused with 400 GEN_API_001")
    void updatePrefixes_unknownKind_isRefusedWith400() throws Exception {
        // Arrange
        Tenant tenant = newTenant();

        // Act
        ResultActions result = putAs(tenant, tenant.admin().getUser(), body("TICKET", "TKT"));

        // Assert
        result.andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("GEN_API_001"));
        assertThat(savedRows(tenant)).isZero();
    }

    @Test
    @DisplayName("A saved control prefix is used by the next created control, and the counter carries on")
    void savedControlPrefix_isUsedByTheNextControl() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        putAs(tenant, tenant.admin().getUser(), body("CONTROL", "ISMS")).andExpect(status().isOk());

        // Act
        ResultActions create = mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(tenant.admin().getUser()),
                "{\"name\":\"Disk encryption\",\"expected\":\"expected\",\"weight\":5}"));

        // Assert
        create.andExpect(status().isCreated()).andExpect(jsonPath("$.data.key").value("ISMS-01"));
    }

    @Test
    @DisplayName("A saved policy prefix is used by the next created policy")
    void savedPolicyPrefix_isUsedByTheNextPolicy() throws Exception {
        // Arrange
        Tenant tenant = newTenant();
        putAs(tenant, tenant.admin().getUser(), body("POLICY", "POLX")).andExpect(status().isOk());

        // Act
        ResultActions create = mockMvc.perform(in(tenant, post(POLICIES), jwtOf(tenant.admin().getUser()),
                "{\"title\":\"Access policy\",\"ownerId\":\"" + tenant.admin().getUser().getId() + "\","
                        + "\"body\":\"## Purpose\\n\\nProtect information.\",\"controlIds\":[]}"));

        // Assert
        create.andExpect(status().isCreated()).andExpect(jsonPath("$.data.key").value("POLX-01"));
    }
}
