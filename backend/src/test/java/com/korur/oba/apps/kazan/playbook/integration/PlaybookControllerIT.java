package com.korur.oba.apps.kazan.playbook.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.support.AbstractTenantIT;

/**
 * The playbook endpoints over HTTP on the real application and database: keys from the PLAYBOOK sequence, the
 * runbook set listed by runbook number with each runbook's key and title, a runbook named twice or foreign refused,
 * an update that keeps, drops and adds runbooks, a runbook soft deleted behind the check left out of reads and
 * writes, the version lock, member reads and admin writes, the soft delete, and a runbook that a playbook lists
 * refused for delete.
 */
class PlaybookControllerIT extends AbstractTenantIT {

    private Tenant tenant;
    private RequestPostProcessor owner;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        owner = jwtOf(tenant.owner().getUser());
    }

    private String createRunbook(Tenant target, String title) throws Exception {
        String body = "{\"title\":\"" + title + "\","
                + "\"controlIds\":[],\"assetIds\":[],\"steps\":[{\"title\":\"Do it\",\"instructions\":\"Do it.\","
                + "\"command\":null,\"expectedOutcome\":\"Done.\"}]}";
        MvcResult created = mockMvc.perform(in(target, post("/kazan/runbooks"), jwtOf(target.owner().getUser()),
                        body))
                .andExpect(status().isCreated()).andReturn();
        return read(created, "$.data.id");
    }

    private static String entry(String runbookId) {
        return "\"" + runbookId + "\"";
    }

    private static String body(List<String> entries, Long version) {
        String versionJson = "";
        // A create sends no version; an update sends the one it read.
        if (version != null) {
            versionJson = ",\"version\":" + version;
        }
        return "{\"title\":\"Database outage\",\"description\":\"The database is down.\","
                + "\"controlIds\":[],\"runbookIds\":["
                + String.join(",", entries) + "]" + versionJson + "}";
    }

    private MvcResult create(List<String> entries) throws Exception {
        return mockMvc.perform(in(tenant, post("/kazan/playbooks"), owner, body(entries, null)))
                .andExpect(status().isCreated()).andReturn();
    }

    private long storedVersion(String playbookId) {
        return jdbcTemplate.queryForObject("SELECT version FROM kazan.playbooks WHERE id = ?", Long.class,
                UUID.fromString(playbookId));
    }

    private List<String> storedRunbooks(String playbookId) {
        return jdbcTemplate.queryForList(
                "SELECT runbook_id::text FROM kazan.playbook_runbooks WHERE playbook_id = ?",
                String.class, UUID.fromString(playbookId));
    }

    @Test
    @DisplayName("A create keys the playbook KPBK-01, stores the runbook set and lists it by runbook number with key "
            + "and title")
    void create_storesSetAndListsItByRunbookNumber() throws Exception {
        String restore = createRunbook(tenant, "Restore");
        String failover = createRunbook(tenant, "Fail over");

        MvcResult created = create(List.of(entry(failover), entry(restore)));
        String playbookId = read(created, "$.data.id");

        assertThat(read(created, "$.data.key")).isEqualTo("KPBK-01");
        mockMvc.perform(in(tenant, get("/kazan/playbooks/" + playbookId), owner, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runbooks.length()").value(2))
                .andExpect(jsonPath("$.data.runbooks[0].runbookId").value(restore))
                .andExpect(jsonPath("$.data.runbooks[0].runbookKey").value("KRBK-01"))
                .andExpect(jsonPath("$.data.runbooks[0].runbookTitle").value("Restore"))
                .andExpect(jsonPath("$.data.runbooks[1].runbookId").value(failover))
                .andExpect(jsonPath("$.data.runbooks[1].runbookKey").value("KRBK-02"));
        assertThat(storedRunbooks(playbookId)).containsExactlyInAnyOrder(failover, restore);
        mockMvc.perform(in(tenant, get("/kazan/playbooks").param("key", "kpbk-01"), owner, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].runbookCount").value(2));
    }

    @Test
    @DisplayName("A runbook named twice is refused with 422 GEN_VAL_001 on runbookIds naming it")
    void create_runbookNamedTwice_isRefused() throws Exception {
        String restore = createRunbook(tenant, "Restore");

        mockMvc.perform(in(tenant, post("/kazan/playbooks"), owner,
                        body(List.of(entry(restore), entry(restore)), null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"))
                .andExpect(jsonPath("$.error.errorValues.runbookIds[0]").value(restore));
    }

    @Test
    @DisplayName("A runbook of another organization is refused with 422 KAZ_VAL_095 naming it")
    void create_foreignRunbook_isRefused() throws Exception {
        String foreign = createRunbook(newTenant(), "Foreign");

        mockMvc.perform(in(tenant, post("/kazan/playbooks"), owner, body(List.of(entry(foreign)), null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_095"))
                .andExpect(jsonPath("$.error.errorValues.runbookIds[0]").value(foreign));
    }

    @Test
    @DisplayName("A playbook without runbook IDs, or with the former runbook entries instead, is refused with 422")
    void create_withoutRunbookIds_isRefused() throws Exception {
        String restore = createRunbook(tenant, "Restore");
        String formerEntries = "{\"title\":\"Database outage\",\"runbooks\":[{\"runbookId\":\"" + restore
                + "\",\"condition\":\"Always\"}]}";

        mockMvc.perform(in(tenant, post("/kazan/playbooks"), owner, body(List.of(), null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        mockMvc.perform(in(tenant, post("/kazan/playbooks"), owner, formerEntries))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("An update that keeps one runbook, drops one and adds one commits the new set and raises the "
            + "version by exactly one, so the old version is refused after it")
    void update_keepsDropsAndAddsRunbooks() throws Exception {
        String restore = createRunbook(tenant, "Restore");
        String failover = createRunbook(tenant, "Fail over");
        String notify = createRunbook(tenant, "Notify");
        MvcResult created = create(List.of(entry(restore), entry(failover)));
        String playbookId = read(created, "$.data.id");
        long createdVersion = Long.parseLong(read(created, "$.data.version"));

        MvcResult updated = mockMvc.perform(in(tenant, put("/kazan/playbooks/" + playbookId), owner,
                        body(List.of(entry(notify), entry(restore)), createdVersion)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runbooks.length()").value(2))
                .andExpect(jsonPath("$.data.runbooks[0].runbookId").value(restore))
                .andExpect(jsonPath("$.data.runbooks[1].runbookId").value(notify))
                .andReturn();

        assertThat(storedRunbooks(playbookId)).containsExactlyInAnyOrder(notify, restore);
        // Only the runbook set changed, and the version still moves by exactly one.
        long updatedVersion = Long.parseLong(read(updated, "$.data.version"));
        assertThat(updatedVersion).isEqualTo(createdVersion + 1);
        assertThat(storedVersion(playbookId)).isEqualTo(updatedVersion);
        mockMvc.perform(in(tenant, put("/kazan/playbooks/" + playbookId), owner,
                        body(List.of(entry(restore)), createdVersion)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_041"));
        assertThat(storedVersion(playbookId)).isEqualTo(updatedVersion);
    }

    @Test
    @DisplayName("A runbook soft deleted behind the delete check is left out of the detail and the count, and an "
            + "update of the playbook still saves")
    void softDeletedRunbook_isLeftOutAndUpdateSaves() throws Exception {
        String restore = createRunbook(tenant, "Restore");
        String failover = createRunbook(tenant, "Fail over");
        String notify = createRunbook(tenant, "Notify");
        MvcResult created = create(List.of(entry(restore), entry(failover)));
        String playbookId = read(created, "$.data.id");
        long createdVersion = Long.parseLong(read(created, "$.data.version"));
        // A delete that raced the check: the runbook row is soft deleted while its join row stays.
        jdbcTemplate.update("UPDATE kazan.runbooks SET deleted = true WHERE id = ?", UUID.fromString(failover));

        mockMvc.perform(in(tenant, get("/kazan/playbooks/" + playbookId), owner, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runbooks.length()").value(1))
                .andExpect(jsonPath("$.data.runbooks[0].runbookId").value(restore));
        mockMvc.perform(in(tenant, get("/kazan/playbooks"), owner, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].runbookCount").value(1));
        MvcResult updated = mockMvc.perform(in(tenant, put("/kazan/playbooks/" + playbookId), owner,
                        body(List.of(entry(restore), entry(notify)), createdVersion)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.runbooks.length()").value(2))
                .andExpect(jsonPath("$.data.runbooks[0].runbookId").value(restore))
                .andExpect(jsonPath("$.data.runbooks[1].runbookId").value(notify))
                .andReturn();
        long updatedVersion = Long.parseLong(read(updated, "$.data.version"));
        mockMvc.perform(in(tenant, put("/kazan/playbooks/" + playbookId), owner,
                        body(List.of(entry(failover)), updatedVersion)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_095"));
        // Only the changed join rows are written: the hidden runbook's row stays untouched.
        assertThat(storedRunbooks(playbookId)).containsExactlyInAnyOrder(restore, notify, failover);
    }

    @Test
    @DisplayName("A member reads playbooks but may not write them")
    void member_readsButMayNotWrite() throws Exception {
        String restore = createRunbook(tenant, "Restore");
        String playbookId = read(create(List.of(entry(restore))), "$.data.id");
        RequestPostProcessor member = jwtOf(tenant.member().getUser());

        mockMvc.perform(in(tenant, get("/kazan/playbooks/" + playbookId), member, null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, post("/kazan/playbooks"), member, body(List.of(entry(restore)), null)))
                .andExpect(status().isForbidden());
        mockMvc.perform(in(tenant, delete("/kazan/playbooks/" + playbookId), member, null))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("A playbook of another organization reads as missing")
    void playbookOfAnotherOrganization_readsAsMissing() throws Exception {
        Tenant other = newTenant();
        String foreignRunbook = createRunbook(other, "Foreign");
        MvcResult foreign = mockMvc.perform(in(other, post("/kazan/playbooks"), jwtOf(other.owner().getUser()),
                        body(List.of(entry(foreignRunbook)), null)))
                .andExpect(status().isCreated()).andReturn();

        mockMvc.perform(in(tenant, get("/kazan/playbooks/" + read(foreign, "$.data.id")), owner, null))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_033"));
    }

    @Test
    @DisplayName("A runbook a playbook lists is refused for delete naming the playbook, and may go once the "
            + "playbook is deleted")
    void runbookListedByAPlaybook_isRefusedForDeleteUntilThePlaybookGoes() throws Exception {
        String restore = createRunbook(tenant, "Restore");
        String playbookId = read(create(List.of(entry(restore))), "$.data.id");

        mockMvc.perform(in(tenant, delete("/kazan/runbooks/" + restore), owner, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("KAZ_STA_040"))
                .andExpect(jsonPath("$.error.errorValues.playbookKeys[0]").value("KPBK-01"));

        mockMvc.perform(in(tenant, delete("/kazan/playbooks/" + playbookId), owner, null))
                .andExpect(status().isNoContent());
        mockMvc.perform(in(tenant, get("/kazan/playbooks/" + playbookId), owner, null))
                .andExpect(status().isNotFound());
        mockMvc.perform(in(tenant, delete("/kazan/runbooks/" + restore), owner, null))
                .andExpect(status().isNoContent());
    }

    @Test
    @DisplayName("A playbook of 20 runbooks is stored and one of 21 is refused with 422 GEN_VAL_001")
    void create_twentyRunbooksStored_twentyOneRefused() throws Exception {
        // Arrange: 21 runbooks of the organization.
        List<String> entries = new ArrayList<>();
        for (int index = 0; index < 21; index++) {
            entries.add(entry(createRunbook(tenant, "Runbook " + index)));
        }

        // Act and Assert: 21 runbooks are refused, the first 20 are stored.
        mockMvc.perform(in(tenant, post("/kazan/playbooks"), owner, body(entries, null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        String playbookId = read(create(entries.subList(0, 20)), "$.data.id");
        assertThat(storedRunbooks(playbookId)).hasSize(20);
    }

    @Test
    @DisplayName("A guest reads and writes no playbook, and a member lists them by title search")
    void guest_isRefused_memberSearchesByTitle() throws Exception {
        // Arrange
        String restore = createRunbook(tenant, "Restore");
        create(List.of(entry(restore)));
        RequestPostProcessor guest = jwtOf(createActiveMember(tenant.organization(), tenant.domain(),
                OrganizationMemberRole.GUEST).getUser());
        RequestPostProcessor member = jwtOf(tenant.member().getUser());

        // Act and Assert
        mockMvc.perform(in(tenant, get("/kazan/playbooks"), guest, null)).andExpect(status().isForbidden());
        mockMvc.perform(in(tenant, post("/kazan/playbooks"), guest, body(List.of(entry(restore)), null)))
                .andExpect(status().isForbidden());
        mockMvc.perform(in(tenant, get("/kazan/playbooks").param("search", "database"), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1));
        mockMvc.perform(in(tenant, get("/kazan/playbooks").param("search", "no such title"), member, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    @DisplayName("An update naming a foreign runbook, a runbook twice, or a missing playbook is refused and changes "
            + "nothing")
    void update_refusals_changeNothing() throws Exception {
        // Arrange
        String restore = createRunbook(tenant, "Restore");
        String foreign = createRunbook(newTenant(), "Foreign");
        MvcResult created = create(List.of(entry(restore)));
        String playbookId = read(created, "$.data.id");
        long version = Long.parseLong(read(created, "$.data.version"));

        // Act and Assert
        mockMvc.perform(in(tenant, put("/kazan/playbooks/" + playbookId), owner,
                        body(List.of(entry(foreign)), version)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_095"));
        mockMvc.perform(in(tenant, put("/kazan/playbooks/" + playbookId), owner,
                        body(List.of(entry(restore), entry(restore)), version)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("GEN_VAL_001"));
        mockMvc.perform(in(tenant, put("/kazan/playbooks/" + UUID.randomUUID()), owner,
                        body(List.of(entry(restore)), version)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("KAZ_NOT_033"));
        assertThat(storedRunbooks(playbookId)).containsExactly(restore);
    }
}
