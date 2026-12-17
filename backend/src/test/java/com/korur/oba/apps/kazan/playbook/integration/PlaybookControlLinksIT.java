package com.korur.oba.apps.kazan.playbook.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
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
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Proves the controls a playbook implements and the assets it derives from its runbooks over HTTP on the real
 * application and database: a create stores the controls and the detail shows them, the detail shows each asset
 * its runbooks act on once, an update replaces the controls as a whole, and a control of another organization is
 * refused with 422 naming its ID, with nothing stored.
 *
 * Bigger picture:
 * A playbook links no asset itself; the assets it protects are those of its runbooks, so they can never drift
 * from the procedures it actually runs.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-17
 * @updated 2026-12-17
 */
@DisplayName("Playbook control links and derived assets")
class PlaybookControlLinksIT extends AbstractTenantIT {

    private Tenant tenant;
    private Tenant otherTenant;
    private RequestPostProcessor owner;

    /**
     * Creates the organization under test and a second one whose controls must stay out.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     */
    @BeforeEach
    void setUp() {
        tenant = newTenant();
        otherTenant = newTenant();
        owner = jwtOf(tenant.owner().getUser());
    }

    private String createControl(Tenant inTenant, String name) throws Exception {
        return read(mockMvc.perform(in(inTenant, post("/kazan/compliance/controls"),
                        jwtOf(inTenant.admin().getUser()),
                        "{\"name\":\"" + name + "\",\"expected\":\"It holds\",\"weight\":5}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private String createAsset(String name) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/compliance/assets"),
                        jwtOf(tenant.admin().getUser()),
                        ("{\"name\":\"%s\",\"category\":\"INFRASTRUCTURE\",\"ownerId\":\"%s\","
                                + "\"confidentiality\":\"HIGH\",\"integrity\":\"HIGH\",\"availability\":\"LOW\"}")
                                .formatted(name, tenant.owner().getUser().getId())))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private static String quoted(List<String> ids) {
        List<String> quotedIds = new ArrayList<>();
        for (String id : ids) {
            quotedIds.add("\"" + id + "\"");
        }
        return "[" + String.join(",", quotedIds) + "]";
    }

    private String createRunbook(String title, List<String> assetIds) throws Exception {
        return read(mockMvc.perform(in(tenant, post("/kazan/runbooks"), owner,
                        "{\"title\":\"" + title + "\",\"controlIds\":[],\"assetIds\":" + quoted(assetIds)
                                + ",\"steps\":[{\"title\":\"Do it\",\"instructions\":\"Do it.\","
                                + "\"command\":null,\"expectedOutcome\":\"Done.\"}]}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private static String body(List<String> runbookIds, List<String> controlIds, Long version) {
        String versionJson = "";
        // A create sends no version; an update sends the one it read.
        if (version != null) {
            versionJson = ",\"version\":" + version;
        }
        return "{\"title\":\"Database outage\",\"controlIds\":" + quoted(controlIds) + ",\"runbookIds\":"
                + quoted(runbookIds) + versionJson + "}";
    }

    private List<String> storedControls(String playbookId) {
        return jdbcTemplate.queryForList(
                "SELECT control_id::text FROM kazan.playbook_controls WHERE playbook_id = ?", String.class,
                UUID.fromString(playbookId));
    }

    private long countPlaybooks() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM kazan.playbooks WHERE organization_id = ?",
                Long.class, tenant.organization().getId());
    }

    /**
     * A create stores the controls, and the detail shows them and each asset of the runbooks once.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if a request fails
     */
    @Test
    @DisplayName("A create stores the controls; the detail shows them and each asset of its runbooks once")
    void create_storesTheControlsAndTheDetailDerivesTheAssets() throws Exception {
        // Arrange: two runbooks that share one asset and each act on one more, and a control.
        String sharedAsset = createAsset("Production database");
        String firstAsset = createAsset("Backup vault");
        String secondAsset = createAsset("Cluster");
        String firstRunbook = createRunbook("Restore", List.of(sharedAsset, firstAsset));
        String secondRunbook = createRunbook("Fail over", List.of(sharedAsset, secondAsset));
        String controlId = createControl(tenant, "Incidents are handled");

        // Act: the playbook is created with both runbooks and the control.
        MvcResult created = mockMvc.perform(in(tenant, post("/kazan/playbooks"), owner,
                        body(List.of(firstRunbook, secondRunbook), List.of(controlId), null)))
                .andExpect(status().isCreated()).andReturn();
        String playbookId = read(created, "$.data.id");

        // Assert: the control is stored, and the detail shows it and the three distinct assets.
        assertThat(storedControls(playbookId)).containsExactly(controlId);
        mockMvc.perform(in(tenant, get("/kazan/playbooks/" + playbookId), owner, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.controls.length()").value(1))
                .andExpect(jsonPath("$.data.controls[0].id").value(controlId))
                .andExpect(jsonPath("$.data.controls[0].key").value("KCTL-01"))
                .andExpect(jsonPath("$.data.controls[0].name").value("Incidents are handled"))
                .andExpect(jsonPath("$.data.assets.length()").value(3))
                .andExpect(jsonPath("$.data.assets[*].id").value(containsInAnyOrder(sharedAsset, firstAsset,
                        secondAsset)));
    }

    /**
     * An update replaces the controls as a whole.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if a request fails
     */
    @Test
    @DisplayName("An update replaces the controls as a whole")
    void update_replacesTheControls() throws Exception {
        // Arrange: a playbook linked to one control, and a second control.
        String runbookId = createRunbook("Restore", List.of());
        String firstControl = createControl(tenant, "Backups are tested");
        String secondControl = createControl(tenant, "Incidents are handled");
        MvcResult created = mockMvc.perform(in(tenant, post("/kazan/playbooks"), owner,
                        body(List.of(runbookId), List.of(firstControl), null)))
                .andExpect(status().isCreated()).andReturn();
        String playbookId = read(created, "$.data.id");

        // Act: the update names only the second control.
        mockMvc.perform(in(tenant, put("/kazan/playbooks/" + playbookId), owner,
                        body(List.of(runbookId), List.of(secondControl),
                                Long.parseLong(read(created, "$.data.version")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.controls.length()").value(1))
                .andExpect(jsonPath("$.data.controls[0].id").value(secondControl))
                .andExpect(jsonPath("$.data.assets.length()").value(0));

        // Assert: the stored links are exactly the new one.
        assertThat(storedControls(playbookId)).containsExactly(secondControl);
    }

    /**
     * A control of another organization is refused with KAZ_VAL_108 and no playbook is stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if a request fails
     */
    @Test
    @DisplayName("A control of another organization is refused with 422 KAZ_VAL_108 naming its ID")
    void foreignControl_isRefused() throws Exception {
        // Arrange: a runbook of the organization and a control of the other one.
        String runbookId = createRunbook("Restore", List.of());
        String foreignControl = createControl(otherTenant, "Their control");

        // Act and Assert: the create is refused and names the control.
        mockMvc.perform(in(tenant, post("/kazan/playbooks"), owner,
                        body(List.of(runbookId), List.of(foreignControl), null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_108"))
                .andExpect(jsonPath("$.error.errorValues.controlIds[0]").value(foreignControl));
        assertThat(countPlaybooks()).isZero();
    }
}
