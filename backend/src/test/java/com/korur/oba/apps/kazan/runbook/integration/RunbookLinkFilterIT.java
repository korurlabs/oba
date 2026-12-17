package com.korur.oba.apps.kazan.runbook.integration;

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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 2. Third-party
import com.jayway.jsonpath.JsonPath;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.support.AbstractTenantIT;

/**
 * Purpose:
 * Proves the control and asset filters of the runbook list over HTTP on the real application and database: a
 * control or an asset lists exactly the runbooks linked to it, a deleted runbook is left out, and a control or
 * asset of another organization lists none of this organization's runbooks.
 *
 * Bigger picture:
 * These filters are how a control or an asset screen shows the runbooks behind it. The join tables carry no
 * organization column, so the organization scope of the list is what keeps another organization's runbooks off
 * the screen.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-17
 * @updated 2026-12-17
 */
@DisplayName("Runbook list control and asset filters")
class RunbookLinkFilterIT extends AbstractTenantIT {

    private Tenant tenant;
    private Tenant otherTenant;
    private RequestPostProcessor owner;

    /**
     * Creates the organization under test and a second one whose runbooks must stay out.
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

    private String createRunbook(Tenant inTenant, String title, List<String> controlIds, List<String> assetIds)
            throws Exception {
        return read(mockMvc.perform(in(inTenant, post("/kazan/runbooks"), jwtOf(inTenant.owner().getUser()),
                        "{\"title\":\"" + title + "\",\"controlIds\":" + quoted(controlIds) + ",\"assetIds\":"
                                + quoted(assetIds) + ",\"steps\":[{\"title\":\"Do it\",\"instructions\":\"Do it.\","
                                + "\"command\":null,\"expectedOutcome\":\"Done.\"}]}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private List<String> listedIds(String filter, String id) throws Exception {
        MvcResult list = mockMvc.perform(in(tenant, get("/kazan/runbooks").param(filter, id), owner, null))
                .andExpect(status().isOk()).andReturn();
        return JsonPath.read(list.getResponse().getContentAsString(), "$.data[*].id");
    }

    /**
     * The control filter lists exactly the runbooks that carry out the control, in number order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if a request fails
     */
    @Test
    @DisplayName("controlId lists exactly the runbooks that carry out the control")
    void controlFilter_listsTheLinkedRunbooks() throws Exception {
        // Arrange: two runbooks carry out the control, a third carries out another one.
        String controlId = createControl(tenant, "Backups are tested");
        String otherControl = createControl(tenant, "Incidents are handled");
        String first = createRunbook(tenant, "Restore", List.of(controlId), List.of());
        String second = createRunbook(tenant, "Verify", List.of(controlId, otherControl), List.of());
        createRunbook(tenant, "Escalate", List.of(otherControl), List.of());

        // Act: the list is filtered by the control.
        List<String> listed = listedIds("controlId", controlId);

        // Assert: only the two linked runbooks are listed.
        assertThat(listed).containsExactly(first, second);
    }

    /**
     * The asset filter lists exactly the runbooks that act on the asset.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if a request fails
     */
    @Test
    @DisplayName("assetId lists exactly the runbooks that act on the asset")
    void assetFilter_listsTheLinkedRunbooks() throws Exception {
        // Arrange: one runbook acts on the asset, another on a different asset.
        String assetId = createAsset(tenant, "Production database");
        String otherAsset = createAsset(tenant, "Cluster");
        String linked = createRunbook(tenant, "Restore", List.of(), List.of(assetId));
        createRunbook(tenant, "Fail over", List.of(), List.of(otherAsset));

        // Act: the list is filtered by the asset.
        List<String> listed = listedIds("assetId", assetId);

        // Assert: only the linked runbook is listed.
        assertThat(listed).containsExactly(linked);
    }

    /**
     * A deleted runbook is left out of both filtered lists.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if a request fails
     */
    @Test
    @DisplayName("A deleted runbook is left out of the control and asset lists")
    void deletedRunbook_isLeftOut() throws Exception {
        // Arrange: two runbooks linked to the same control and asset, one of them deleted.
        String controlId = createControl(tenant, "Backups are tested");
        String assetId = createAsset(tenant, "Production database");
        String kept = createRunbook(tenant, "Restore", List.of(controlId), List.of(assetId));
        String deleted = createRunbook(tenant, "Old restore", List.of(controlId), List.of(assetId));
        mockMvc.perform(in(tenant, delete("/kazan/runbooks/" + deleted), jwtOf(tenant.admin().getUser()), null))
                .andExpect(status().isNoContent());

        // Act: the lists are filtered by the control and by the asset.
        List<String> byControl = listedIds("controlId", controlId);
        List<String> byAsset = listedIds("assetId", assetId);

        // Assert: only the live runbook is listed.
        assertThat(byControl).containsExactly(kept);
        assertThat(byAsset).containsExactly(kept);
    }

    /**
     * A control or asset of another organization lists none of this organization's runbooks, and another
     * organization's runbooks never show here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if a request fails
     */
    @Test
    @DisplayName("A control or asset of another organization lists no runbook")
    void foreignControlOrAsset_listsNothing() throws Exception {
        // Arrange: the other organization has a runbook linked to its own control and asset, and this
        // organization has one runbook of its own.
        String foreignControl = createControl(otherTenant, "Their control");
        String foreignAsset = createAsset(otherTenant, "Their database");
        createRunbook(otherTenant, "Their restore", List.of(foreignControl), List.of(foreignAsset));
        createRunbook(tenant, "Our restore", List.of(), List.of());

        // Act: this organization filters by the other organization's control and asset, and by an unknown ID.
        List<String> byForeignControl = listedIds("controlId", foreignControl);
        List<String> byForeignAsset = listedIds("assetId", foreignAsset);
        List<String> byUnknownControl = listedIds("controlId", UUID.randomUUID().toString());

        // Assert: nothing is listed.
        assertThat(byForeignControl).isEmpty();
        assertThat(byForeignAsset).isEmpty();
        assertThat(byUnknownControl).isEmpty();
    }
}
