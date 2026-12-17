package com.korur.oba.apps.kazan.runbook.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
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
 * Proves the controls a runbook implements and the assets it acts on over HTTP on the real application and
 * database: a create stores both sets and the detail shows them with key and name, an update replaces them as a
 * whole, and a control or asset of another organization is refused with 422 naming its ID, with nothing stored.
 *
 * Bigger picture:
 * The join tables carry no organization column, so the refusal of a foreign ID is the only thing that keeps one
 * organization's control or asset out of another's procedures.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-17
 * @updated 2026-12-17
 */
@DisplayName("Runbook control and asset links")
class RunbookControlLinksIT extends AbstractTenantIT {

    private Tenant tenant;
    private Tenant otherTenant;
    private RequestPostProcessor owner;

    /**
     * Creates the organization under test and a second one whose controls and assets must stay out.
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

    private String createAsset(Tenant inTenant, String name) throws Exception {
        return read(mockMvc.perform(in(inTenant, post("/kazan/compliance/assets"),
                        jwtOf(inTenant.admin().getUser()),
                        ("{\"name\":\"%s\",\"category\":\"INFRASTRUCTURE\",\"ownerId\":\"%s\","
                                + "\"confidentiality\":\"HIGH\",\"integrity\":\"HIGH\",\"availability\":\"LOW\"}")
                                .formatted(name, inTenant.owner().getUser().getId())))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private static String quoted(List<String> ids) {
        List<String> quotedIds = new ArrayList<>();
        for (String id : ids) {
            quotedIds.add("\"" + id + "\"");
        }
        return "[" + String.join(",", quotedIds) + "]";
    }

    private static String body(List<String> controlIds, List<String> assetIds, Long version) {
        String versionJson = "";
        // A create sends no version; an update sends the one it read.
        if (version != null) {
            versionJson = ",\"version\":" + version;
        }
        return "{\"title\":\"Backup restore\",\"controlIds\":" + quoted(controlIds) + ",\"assetIds\":"
                + quoted(assetIds) + ",\"steps\":[{\"title\":\"Restore\",\"instructions\":\"Restore the backup.\","
                + "\"command\":null,\"expectedOutcome\":\"Service back.\"}]" + versionJson + "}";
    }

    private List<String> storedControls(String runbookId) {
        return jdbcTemplate.queryForList("SELECT control_id::text FROM kazan.runbook_controls WHERE runbook_id = ?",
                String.class, UUID.fromString(runbookId));
    }

    private List<String> storedAssets(String runbookId) {
        return jdbcTemplate.queryForList("SELECT asset_id::text FROM kazan.runbook_assets WHERE runbook_id = ?",
                String.class, UUID.fromString(runbookId));
    }

    private long countRunbooks() {
        return jdbcTemplate.queryForObject("SELECT count(*) FROM kazan.runbooks WHERE organization_id = ?",
                Long.class, tenant.organization().getId());
    }

    /**
     * A create stores the control and asset links, and the detail shows them with their key and name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if a request fails
     */
    @Test
    @DisplayName("A create stores the controls and assets and the detail shows them with key and name")
    void create_storesTheLinksAndTheDetailShowsThem() throws Exception {
        // Arrange: a control and an asset of the organization.
        String controlId = createControl(tenant, "Backups are tested");
        String assetId = createAsset(tenant, "Production database");

        // Act: the runbook is created with both.
        MvcResult created = mockMvc.perform(in(tenant, post("/kazan/runbooks"), owner,
                        body(List.of(controlId), List.of(assetId), null)))
                .andExpect(status().isCreated()).andReturn();
        String runbookId = read(created, "$.data.id");

        // Assert: the links are stored and the detail shows them.
        assertThat(storedControls(runbookId)).containsExactly(controlId);
        assertThat(storedAssets(runbookId)).containsExactly(assetId);
        mockMvc.perform(in(tenant, get("/kazan/runbooks/" + runbookId), owner, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.controls.length()").value(1))
                .andExpect(jsonPath("$.data.controls[0].id").value(controlId))
                .andExpect(jsonPath("$.data.controls[0].key").value("KCTL-01"))
                .andExpect(jsonPath("$.data.controls[0].name").value("Backups are tested"))
                .andExpect(jsonPath("$.data.assets.length()").value(1))
                .andExpect(jsonPath("$.data.assets[0].id").value(assetId))
                .andExpect(jsonPath("$.data.assets[0].name").value("Production database"));
    }

    /**
     * An update replaces the control and asset links as a whole.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if a request fails
     */
    @Test
    @DisplayName("An update replaces the controls and assets as a whole")
    void update_replacesTheLinks() throws Exception {
        // Arrange: a runbook linked to one control and one asset, and a second control.
        String firstControl = createControl(tenant, "Backups are tested");
        String secondControl = createControl(tenant, "Incidents are handled");
        String assetId = createAsset(tenant, "Production database");
        MvcResult created = mockMvc.perform(in(tenant, post("/kazan/runbooks"), owner,
                        body(List.of(firstControl), List.of(assetId), null)))
                .andExpect(status().isCreated()).andReturn();
        String runbookId = read(created, "$.data.id");

        // Act: the update names only the second control and no asset.
        mockMvc.perform(in(tenant, put("/kazan/runbooks/" + runbookId), owner,
                        body(List.of(secondControl), List.of(), Long.parseLong(read(created, "$.data.version")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.controls.length()").value(1))
                .andExpect(jsonPath("$.data.controls[0].id").value(secondControl))
                .andExpect(jsonPath("$.data.assets.length()").value(0));

        // Assert: the stored links are exactly the new ones.
        assertThat(storedControls(runbookId)).containsExactly(secondControl);
        assertThat(storedAssets(runbookId)).isEmpty();
    }

    /**
     * A control of another organization is refused with KAZ_VAL_106 and no runbook is stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if a request fails
     */
    @Test
    @DisplayName("A control of another organization is refused with 422 KAZ_VAL_106 naming its ID")
    void foreignControl_isRefused() throws Exception {
        // Arrange: a control of the other organization.
        String foreignControl = createControl(otherTenant, "Their control");

        // Act and Assert: the create is refused and names the control.
        mockMvc.perform(in(tenant, post("/kazan/runbooks"), owner, body(List.of(foreignControl), List.of(), null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_106"))
                .andExpect(jsonPath("$.error.errorValues.controlIds[0]").value(foreignControl));
        assertThat(countRunbooks()).isZero();
    }

    /**
     * An asset of another organization is refused with KAZ_VAL_107 and no runbook is stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if a request fails
     */
    @Test
    @DisplayName("An asset of another organization is refused with 422 KAZ_VAL_107 naming its ID")
    void foreignAsset_isRefused() throws Exception {
        // Arrange: an asset of the other organization.
        String foreignAsset = createAsset(otherTenant, "Their database");

        // Act and Assert: the create is refused and names the asset.
        mockMvc.perform(in(tenant, post("/kazan/runbooks"), owner, body(List.of(), List.of(foreignAsset), null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.error.code").value("KAZ_VAL_107"))
                .andExpect(jsonPath("$.error.errorValues.assetIds[0]").value(foreignAsset));
        assertThat(countRunbooks()).isZero();
    }
}
