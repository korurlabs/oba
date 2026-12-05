package com.korur.oba.apps.kazan.compliance.controller.integration;

// 1. Framework-level
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * The keys of compliance controls against the Flyway-migrated database: a create hands out the next number
 * with the prefix in force, a deleted number is never handed out again, a prefix change affects new controls
 * only, concurrent creates get distinct numbers, an edit keeps the key, and the key filter of the list ignores case
 * and never finds a control of another organization.
 */
class ComplianceControlKeyIT extends AbstractTenantIT {

    private static final String CONTROLS = "/kazan/compliance/controls";
    private static final String SETTINGS = "/kazan/compliance/settings";

    private static String body(String name) {
        return "{\"name\":\"%s\",\"expected\":\"expected\",\"weight\":5}".formatted(name);
    }

    private MvcResult create(Tenant tenant, String name) throws Exception {
        return mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(tenant.admin().getUser()), body(name)))
                .andExpect(status().isCreated()).andReturn();
    }

    private String createKey(Tenant tenant, String name) throws Exception {
        return read(create(tenant, name), "$.data.key");
    }

    private void setPrefix(Tenant tenant, String prefix) throws Exception {
        mockMvc.perform(in(tenant, put(SETTINGS), jwtOf(tenant.admin().getUser()),
                "{\"controlKeyPrefix\":\"" + prefix + "\"}")).andExpect(status().isOk());
    }

    private List<String> listKeys(Tenant tenant) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, get(CONTROLS), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andReturn();
        return com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.data[*].key");
    }

    @Test
    void createControl_firstCreateWithoutASettingsRow_getsKctl1AndCreatesTheRow() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(tenant.admin().getUser()), body("First")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.key").value("KCTL-1"))
                .andExpect(jsonPath("$.data.number").value(1))
                .andExpect(jsonPath("$.data.name").value("First"));

        assertThat(count("SELECT count(*) FROM kazan.compliance_settings WHERE organization_id = ? "
                + "AND control_key_counter = 1 AND control_key_prefix = 'KCTL' AND created_by IS NULL",
                tenant.organization().getId())).isEqualTo(1);
    }

    @Test
    void createControl_afterTheMigratedControls_continuesTheCounterWithoutPadding() throws Exception {
        Tenant tenant = newTenant();
        jdbcTemplate.update("INSERT INTO kazan.compliance_settings (organization_id, control_key_counter) "
                + "VALUES (?, 88)", tenant.organization().getId());

        assertThat(createKey(tenant, "eighty-nine")).isEqualTo("KCTL-89");
    }

    @Test
    void deleteControl_thenCreate_neverReusesTheNumber() throws Exception {
        Tenant tenant = newTenant();
        jdbcTemplate.update("INSERT INTO kazan.compliance_settings (organization_id, control_key_counter) "
                + "VALUES (?, 88)", tenant.organization().getId());
        String id = read(create(tenant, "eighty-nine"), "$.data.id");

        mockMvc.perform(in(tenant, delete(CONTROLS + "/" + id), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isOk());

        assertThat(createKey(tenant, "ninety")).isEqualTo("KCTL-90");
        mockMvc.perform(in(tenant, get(CONTROLS).param("key", "KCTL-89"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void createControl_afterAPrefixChange_usesTheNewPrefixAndTheNextNumberAndOldKeysStay() throws Exception {
        Tenant tenant = newTenant();
        createKey(tenant, "one");
        createKey(tenant, "two");

        setPrefix(tenant, "ISMS");

        assertThat(createKey(tenant, "three")).isEqualTo("ISMS-3");
        assertThat(listKeys(tenant)).containsExactlyInAnyOrder("KCTL-1", "KCTL-2", "ISMS-3");
        assertThat(count("SELECT control_key_counter FROM kazan.compliance_settings WHERE organization_id = ?",
                tenant.organization().getId())).isEqualTo(3);
    }

    @Test
    void createControl_concurrentCreates_getDistinctNumbersAndKeys() throws Exception {
        Tenant tenant = newTenant();
        int creators = 8;
        ExecutorService pool = Executors.newFixedThreadPool(creators);
        try {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<MvcResult>> futures = new ArrayList<>();
            for (int index = 0; index < creators; index++) {
                String name = "race " + index;
                futures.add(pool.submit(() -> {
                    start.await();
                    return mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(tenant.admin().getUser()), body(name)))
                            .andReturn();
                }));
            }
            start.countDown();

            Set<String> keys = new HashSet<>();
            Set<Integer> numbers = new HashSet<>();
            for (Future<MvcResult> future : futures) {
                MvcResult result = future.get(60, TimeUnit.SECONDS);
                assertThat(result.getResponse().getStatus()).as(result.getResponse().getContentAsString())
                        .isEqualTo(201);
                keys.add(read(result, "$.data.key"));
                numbers.add(Integer.valueOf(read(result, "$.data.number")));
            }
            assertThat(keys).hasSize(creators);
            assertThat(numbers).containsExactlyInAnyOrder(1, 2, 3, 4, 5, 6, 7, 8);
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void createControl_nameTaken_handsOutNoNumber() throws Exception {
        Tenant tenant = newTenant();
        createKey(tenant, "taken");

        mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(tenant.admin().getUser()), body("taken")))
                .andExpect(status().isConflict());

        assertThat(createKey(tenant, "next")).isEqualTo("KCTL-2");
    }

    @Test
    void updateControl_keepsTheKeyAndTheNumber() throws Exception {
        Tenant tenant = newTenant();
        String id = read(create(tenant, "before"), "$.data.id");

        mockMvc.perform(in(tenant, put(CONTROLS + "/" + id), jwtOf(tenant.admin().getUser()), body("after")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value("KCTL-1"))
                .andExpect(jsonPath("$.data.number").value(1))
                .andExpect(jsonPath("$.data.name").value("after"));
    }

    @Test
    void listControls_keyFilterInAnyCase_answersOnlyThatControlToAMember() throws Exception {
        Tenant tenant = newTenant();
        createKey(tenant, "one");
        String id = read(create(tenant, "two"), "$.data.id");

        mockMvc.perform(in(tenant, get(CONTROLS).param("key", " kctl-2 "), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(id))
                .andExpect(jsonPath("$.data[0].key").value("KCTL-2"))
                .andExpect(jsonPath("$.data[0].name").value("two"));
    }

    @Test
    void listControls_keyAndStatusFilters_bothApply() throws Exception {
        Tenant tenant = newTenant();
        createKey(tenant, "one");

        mockMvc.perform(in(tenant, get(CONTROLS).param("key", "KCTL-1").param("status", "DONE"),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(in(tenant, get(CONTROLS).param("key", "KCTL-1").param("status", "NOT_STARTED"),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(1));
    }

    @Test
    void listControls_keyFilterLongerThan32_answers422() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, get(CONTROLS).param("key", "K".repeat(33)), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void listControls_unknownKey_answersAnEmptyList() throws Exception {
        Tenant tenant = newTenant();
        createKey(tenant, "one");

        mockMvc.perform(in(tenant, get(CONTROLS).param("key", "KCTL-2"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void listControls_keyOfAnotherOrganization_answersAnEmptyList() throws Exception {
        Tenant tenantA = newTenant();
        Tenant tenantB = newTenant();
        createKey(tenantA, "private");

        mockMvc.perform(in(tenantB, get(CONTROLS).param("key", "KCTL-1"), jwtOf(tenantB.member().getUser()), null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void sameKeyInTwoOrganizations_eachOrganizationCountsOnItsOwn() throws Exception {
        Tenant tenantA = newTenant();
        Tenant tenantB = newTenant();
        createKey(tenantA, "a1");
        createKey(tenantA, "a2");

        assertThat(createKey(tenantB, "b1")).isEqualTo("KCTL-1");
        mockMvc.perform(in(tenantB, get(CONTROLS).param("key", "KCTL-1"), jwtOf(tenantB.member().getUser()), null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].name").value("b1"));
    }
}
