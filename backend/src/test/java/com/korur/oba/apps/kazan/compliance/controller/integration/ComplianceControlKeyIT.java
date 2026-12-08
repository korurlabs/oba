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
 * only, concurrent creates get distinct numbers, and an edit keeps the key. The list filters by an exact key
 * (case ignored, no partial match) and searches key and name (partial, case ignored, LIKE wildcards taken
 * literally); neither ever finds a control of another organization.
 */
class ComplianceControlKeyIT extends AbstractTenantIT {

    private static final String CONTROLS = "/kazan/compliance/controls";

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
        mockMvc.perform(in(tenant, put("/organizations/" + tenant.id() + "/key-sequences"),
                jwtOf(tenant.admin().getUser()),
                "{\"prefixes\":[{\"kind\":\"CONTROL\",\"prefix\":\"" + prefix + "\"}]}")).andExpect(status().isOk());
    }

    private List<String> listKeys(Tenant tenant) throws Exception {
        return listKeys(tenant, "");
    }

    private List<String> listKeys(Tenant tenant, String query) throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, get(CONTROLS + query), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andReturn();
        return com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.data[*].key");
    }

    /** Controls KCTL-01, KCTL-02 and KCTL-20 to KCTL-22, so a partial key match differs from an exact one. */
    private void seedKeys(Tenant tenant) throws Exception {
        createKey(tenant, "Multi-factor sign-in");
        createKey(tenant, "Disk encryption");
        jdbcTemplate.update("UPDATE shrine.key_sequences SET counter = 19 WHERE organization_id = ? AND kind = 'CONTROL'",
                tenant.organization().getId());
        createKey(tenant, "100% patched servers");
        createKey(tenant, "Backup_restore drill");
        createKey(tenant, "Encrypted mail");
    }

    @Test
    void createControl_firstCreateWithoutASequenceRow_getsKctl01AndCreatesTheRow() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(tenant.admin().getUser()), body("First")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.key").value("KCTL-01"))
                .andExpect(jsonPath("$.data.number").value(1))
                .andExpect(jsonPath("$.data.name").value("First"));

        assertThat(count("SELECT count(*) FROM shrine.key_sequences WHERE organization_id = ? "
                + "AND kind = 'CONTROL' AND counter = 1 AND prefix = 'KCTL'",
                tenant.organization().getId())).isEqualTo(1);
    }

    @Test
    void createControl_afterTheMigratedControls_continuesTheCounterWithoutPadding() throws Exception {
        Tenant tenant = newTenant();
        jdbcTemplate.update("INSERT INTO shrine.key_sequences (organization_id, kind, prefix, counter) "
                + "VALUES (?, 'CONTROL', 'KCTL', 88)", tenant.organization().getId());

        assertThat(createKey(tenant, "eighty-nine")).isEqualTo("KCTL-89");
    }

    @Test
    void deleteControl_thenCreate_neverReusesTheNumber() throws Exception {
        Tenant tenant = newTenant();
        jdbcTemplate.update("INSERT INTO shrine.key_sequences (organization_id, kind, prefix, counter) "
                + "VALUES (?, 'CONTROL', 'KCTL', 88)", tenant.organization().getId());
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

        assertThat(createKey(tenant, "three")).isEqualTo("ISMS-03");
        assertThat(listKeys(tenant)).containsExactlyInAnyOrder("KCTL-01", "KCTL-02", "ISMS-03");
        assertThat(count("SELECT counter FROM shrine.key_sequences WHERE organization_id = ? AND kind = 'CONTROL'",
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

        assertThat(createKey(tenant, "next")).isEqualTo("KCTL-02");
    }

    @Test
    void updateControl_keepsTheKeyAndTheNumber() throws Exception {
        Tenant tenant = newTenant();
        String id = read(create(tenant, "before"), "$.data.id");

        mockMvc.perform(in(tenant, put(CONTROLS + "/" + id), jwtOf(tenant.admin().getUser()),
                        "{\"name\":\"after\",\"expected\":\"expected\",\"weight\":5,\"requirementIds\":[],"
                                + "\"assetIds\":[],\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.key").value("KCTL-01"))
                .andExpect(jsonPath("$.data.number").value(1))
                .andExpect(jsonPath("$.data.name").value("after"))
                .andExpect(jsonPath("$.data.version").value(1));
    }

    @Test
    void listControls_keyFilterInAnyCase_answersOnlyThatControlToAMember() throws Exception {
        Tenant tenant = newTenant();
        createKey(tenant, "one");
        String id = read(create(tenant, "two"), "$.data.id");

        mockMvc.perform(in(tenant, get(CONTROLS).param("key", " kctl-02 "), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(id))
                .andExpect(jsonPath("$.data[0].key").value("KCTL-02"))
                .andExpect(jsonPath("$.data[0].name").value("two"));
    }

    @Test
    void listControls_keyAndStatusFilters_bothApply() throws Exception {
        Tenant tenant = newTenant();
        createKey(tenant, "one");

        mockMvc.perform(in(tenant, get(CONTROLS).param("key", "KCTL-01").param("status", "DONE"),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
        mockMvc.perform(in(tenant, get(CONTROLS).param("key", "KCTL-01").param("status", "NOT_STARTED"),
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

        mockMvc.perform(in(tenant, get(CONTROLS).param("key", "KCTL-02"), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void listControls_keyOfAnotherOrganization_answersAnEmptyList() throws Exception {
        Tenant tenantA = newTenant();
        Tenant tenantB = newTenant();
        createKey(tenantA, "private");

        mockMvc.perform(in(tenantB, get(CONTROLS).param("key", "KCTL-01"), jwtOf(tenantB.member().getUser()), null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void listControls_keyFilter_isExactSoAShortKeyNeverFindsALongerOne() throws Exception {
        Tenant tenant = newTenant();
        seedKeys(tenant);

        assertThat(listKeys(tenant, "?key=KCTL-02")).containsExactly("KCTL-02");
        assertThat(listKeys(tenant, "?key=kctl-20")).containsExactly("KCTL-20");
        assertThat(listKeys(tenant, "?key=KCTL")).isEmpty();
        assertThat(listKeys(tenant, "?key=KCTL-2")).as("keys are stored padded").isEmpty();
        assertThat(listKeys(tenant, "?key=KCTL-2%")).as("a wildcard is no wildcard").isEmpty();
        assertThat(listKeys(tenant, "?key=  ")).as("a blank key is no filter").hasSize(5);
    }

    @Test
    void listControls_searchByFullOrPartialKey_matchesEveryKeyThatContainsIt() throws Exception {
        Tenant tenant = newTenant();
        seedKeys(tenant);

        assertThat(listKeys(tenant, "?search=KCTL-01")).containsExactly("KCTL-01");
        assertThat(listKeys(tenant, "?search=KCTL-0")).containsExactlyInAnyOrder("KCTL-01", "KCTL-02");
        assertThat(listKeys(tenant, "?search=KCTL-2")).as("the padded KCTL-02 does not contain KCTL-2")
                .containsExactlyInAnyOrder("KCTL-20", "KCTL-21", "KCTL-22");
        assertThat(listKeys(tenant, "?search=kctl-21")).as("case ignored").containsExactly("KCTL-21");
        assertThat(listKeys(tenant, "?search=  ")).as("a blank search is no search").hasSize(5);
        assertThat(listKeys(tenant, "?search=KCTL-09")).isEmpty();
    }

    @Test
    void listControls_searchByNamePart_ignoresCaseAndMatchesKeyOrName() throws Exception {
        Tenant tenant = newTenant();
        seedKeys(tenant);

        assertThat(listKeys(tenant, "?search=encrypt")).containsExactlyInAnyOrder("KCTL-02", "KCTL-22");
        assertThat(listKeys(tenant, "?search=SIGN-IN")).containsExactly("KCTL-01");
        assertThat(listKeys(tenant, "?search=nothing-matches")).isEmpty();
    }

    @Test
    void listControls_searchWithLikeWildcards_matchesThemLiterally() throws Exception {
        Tenant tenant = newTenant();
        seedKeys(tenant);

        assertThat(listKeys(tenant, "?search=100%")).containsExactly("KCTL-20");
        assertThat(listKeys(tenant, "?search=%")).as("a lone percent sign matches only a literal one")
                .containsExactly("KCTL-20");
        assertThat(listKeys(tenant, "?search=_")).as("an underscore matches only a literal one")
                .containsExactly("KCTL-21");
        assertThat(listKeys(tenant, "?search=KCTL_2")).as("an underscore is not a single-character wildcard")
                .isEmpty();
    }

    @Test
    void listControls_searchKeyAndStatus_combineWithAnd() throws Exception {
        Tenant tenant = newTenant();
        seedKeys(tenant);
        String id = read(mockMvc.perform(in(tenant, get(CONTROLS).param("key", "KCTL-20"),
                jwtOf(tenant.member().getUser()), null)).andReturn(), "$.data[0].id");
        mockMvc.perform(in(tenant, put(CONTROLS + "/" + id + "/status"), jwtOf(tenant.admin().getUser()),
                "{\"status\":\"IN_PROGRESS\",\"version\":0}")).andExpect(status().isOk());

        assertThat(listKeys(tenant, "?search=KCTL-2&status=IN_PROGRESS")).containsExactly("KCTL-20");
        assertThat(listKeys(tenant, "?search=KCTL-2&status=NOT_STARTED")).containsExactlyInAnyOrder("KCTL-21",
                "KCTL-22");
        assertThat(listKeys(tenant, "?key=KCTL-20&search=patched")).containsExactly("KCTL-20");
        assertThat(listKeys(tenant, "?key=KCTL-20&search=mail")).isEmpty();
        assertThat(listKeys(tenant, "?key=KCTL-20&search=KCTL-2&status=NOT_STARTED")).isEmpty();
    }

    @Test
    void listControls_search_keepsTheDisplayOrderWithUncategorizedLast() throws Exception {
        Tenant tenant = newTenant();
        for (String json : List.of(
                "{\"name\":\"box none\",\"expected\":\"e\",\"weight\":5}",
                "{\"name\":\"box compliance\",\"expected\":\"e\",\"weight\":5,\"category\":\"COMPLIANCE\"}",
                "{\"name\":\"box identity b\",\"expected\":\"e\",\"weight\":5,\"category\":\"IDENTITY\"}",
                "{\"name\":\"box identity a\",\"expected\":\"e\",\"weight\":5,\"category\":\"IDENTITY\"}",
                "{\"name\":\"other\",\"expected\":\"e\",\"weight\":5,\"category\":\"IDENTITY\"}")) {
            mockMvc.perform(in(tenant, post(CONTROLS), jwtOf(tenant.admin().getUser()), json))
                    .andExpect(status().isCreated());
        }

        MvcResult result = mockMvc.perform(in(tenant, get(CONTROLS).param("search", " BOX "),
                jwtOf(tenant.member().getUser()), null)).andExpect(status().isOk()).andReturn();
        List<String> names = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(),
                "$.data[*].name");
        assertThat(names).containsExactly("box identity b", "box identity a", "box compliance", "box none");
    }

    @Test
    void listControls_searchLongerThan255_answers422() throws Exception {
        Tenant tenant = newTenant();

        mockMvc.perform(in(tenant, get(CONTROLS).param("search", "s".repeat(256)),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isUnprocessableEntity());
        mockMvc.perform(in(tenant, get(CONTROLS).param("search", "s".repeat(255)),
                        jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk());
    }

    @Test
    void listControls_searchOfAnotherOrganization_answersAnEmptyList() throws Exception {
        Tenant tenantA = newTenant();
        Tenant tenantB = newTenant();
        createKey(tenantA, "private");

        assertThat(listKeys(tenantB, "?search=KCTL-01")).isEmpty();
        assertThat(listKeys(tenantB, "?search=private")).isEmpty();
    }

    @Test
    void sameKeyInTwoOrganizations_eachOrganizationCountsOnItsOwn() throws Exception {
        Tenant tenantA = newTenant();
        Tenant tenantB = newTenant();
        createKey(tenantA, "a1");
        createKey(tenantA, "a2");

        assertThat(createKey(tenantB, "b1")).isEqualTo("KCTL-01");
        mockMvc.perform(in(tenantB, get(CONTROLS).param("key", "KCTL-01"), jwtOf(tenantB.member().getUser()), null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].name").value("b1"));
    }
}
