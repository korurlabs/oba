package com.korur.oba.apps.kazan.playbook.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Playbook steps over HTTP on the real application and database: a create stores the steps as rows in request order,
 * the detail returns them with their IDs, and an update replaces them as a whole, commits past the unique position
 * key and raises the playbook version even when only a step text changes.
 */
class PlaybookStepsIT extends AbstractTenantIT {

    private Tenant tenant;
    private RequestPostProcessor owner;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        owner = jwtOf(tenant.owner().getUser());
    }

    private static String step(String title, String command) {
        String commandJson = "null";
        // A step without a command sends JSON null, not an empty string.
        if (command != null) {
            commandJson = "\"" + command + "\"";
        }
        return "{\"title\":\"" + title + "\",\"instructions\":\"Do " + title + ".\",\"command\":" + commandJson
                + ",\"expectedOutcome\":\"" + title + " done.\"}";
    }

    private static String body(List<String> steps, Long version) {
        String versionJson = "";
        // A create sends no version; an update sends the one it read.
        if (version != null) {
            versionJson = ",\"version\":" + version;
        }
        return "{\"title\":\"Backup restore\",\"steps\":[" + String.join(",", steps) + "]" + versionJson + "}";
    }

    private MvcResult create(List<String> steps) throws Exception {
        return mockMvc.perform(in(tenant, post("/kazan/playbooks"), owner, body(steps, null)))
                .andExpect(status().isCreated()).andReturn();
    }

    private MvcResult update(String playbookId, List<String> steps, long version) throws Exception {
        return mockMvc.perform(in(tenant, put("/kazan/playbooks/" + playbookId), owner, body(steps, version)))
                .andExpect(status().isOk()).andReturn();
    }

    private List<String> storedTitlesInOrder(String playbookId) {
        return jdbcTemplate.queryForList(
                "SELECT title FROM kazan.playbook_steps WHERE playbook_id = ? ORDER BY position", String.class,
                UUID.fromString(playbookId));
    }

    @Test
    @DisplayName("A create stores the steps in request order and the detail returns them with their IDs")
    void create_storesStepsInOrderAndReturnsTheirIds() throws Exception {
        MvcResult created = create(List.of(step("Isolate", null), step("Restore", "pg_restore db")));
        String playbookId = read(created, "$.data.id");

        mockMvc.perform(in(tenant, get("/kazan/playbooks/" + playbookId), owner, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.steps.length()").value(2))
                .andExpect(jsonPath("$.data.steps[0].title").value("Isolate"))
                .andExpect(jsonPath("$.data.steps[0].command").value(nullValue()))
                .andExpect(jsonPath("$.data.steps[1].title").value("Restore"))
                .andExpect(jsonPath("$.data.steps[1].command").value("pg_restore db"))
                .andExpect(jsonPath("$.data.steps[0].id").value(read(created, "$.data.steps[0].id")));
        assertThat(storedTitlesInOrder(playbookId)).containsExactly("Isolate", "Restore");
        mockMvc.perform(in(tenant, get("/kazan/playbooks"), owner, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].stepCount").value(2));
    }

    @Test
    @DisplayName("An update replaces the steps as a whole, in the new order, with new IDs")
    void update_replacesTheStepsAsAWhole() throws Exception {
        MvcResult created = create(List.of(step("Isolate", null), step("Restore", null)));
        String playbookId = read(created, "$.data.id");
        String oldFirstStepId = read(created, "$.data.steps[0].id");

        MvcResult updated = update(playbookId,
                List.of(step("Restore", null), step("Isolate", null), step("Notify", "mail officer")),
                Long.parseLong(read(created, "$.data.version")));

        assertThat(read(updated, "$.data.steps[*].title")).isEqualTo("[\"Restore\",\"Isolate\",\"Notify\"]");
        assertThat(read(updated, "$.data.steps[*].id")).doesNotContain(oldFirstStepId);
        assertThat(storedTitlesInOrder(playbookId)).containsExactly("Restore", "Isolate", "Notify");

        MvcResult shortened = update(playbookId, List.of(step("Notify", null)),
                Long.parseLong(read(updated, "$.data.version")));

        assertThat(read(shortened, "$.data.steps.length()")).isEqualTo("1");
        assertThat(storedTitlesInOrder(playbookId)).containsExactly("Notify");
    }

    @Test
    @DisplayName("An update that changes only a step text raises the version, so the old version is refused after it")
    void stepOnlyUpdate_raisesTheVersion() throws Exception {
        MvcResult created = create(List.of(step("Isolate", null)));
        String playbookId = read(created, "$.data.id");
        long createdVersion = Long.parseLong(read(created, "$.data.version"));

        MvcResult updated = update(playbookId, List.of(step("Isolate", "ip link set eth0 down")), createdVersion);

        assertThat(Long.parseLong(read(updated, "$.data.version"))).isGreaterThan(createdVersion);
        mockMvc.perform(in(tenant, put("/kazan/playbooks/" + playbookId), owner,
                        body(List.of(step("Isolate", null)), createdVersion)))
                .andExpect(status().isConflict());
    }
}
