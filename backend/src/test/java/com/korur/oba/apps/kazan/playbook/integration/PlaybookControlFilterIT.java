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
 * Proves the control filter of the playbook list over HTTP on the real application and database: a control lists
 * exactly the playbooks that carry it out, a deleted playbook is left out, and a control of another organization
 * lists none of this organization's playbooks.
 *
 * Bigger picture:
 * This filter is how a control screen shows the playbooks behind it. The join table carries no organization
 * column, so the organization scope of the list is what keeps another organization's playbooks off the screen.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-17
 * @updated 2026-12-17
 */
@DisplayName("Playbook list control filter")
class PlaybookControlFilterIT extends AbstractTenantIT {

    private Tenant tenant;
    private Tenant otherTenant;
    private RequestPostProcessor owner;

    /**
     * Creates the organization under test and a second one whose playbooks must stay out.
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

    private static String quoted(List<String> ids) {
        List<String> quotedIds = new ArrayList<>();
        for (String id : ids) {
            quotedIds.add("\"" + id + "\"");
        }
        return "[" + String.join(",", quotedIds) + "]";
    }

    private String createRunbook(Tenant inTenant) throws Exception {
        return read(mockMvc.perform(in(inTenant, post("/kazan/runbooks"), jwtOf(inTenant.owner().getUser()),
                        "{\"title\":\"Restore\",\"controlIds\":[],\"assetIds\":[],\"steps\":[{\"title\":\"Do it\","
                                + "\"instructions\":\"Do it.\",\"command\":null,\"expectedOutcome\":\"Done.\"}]}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private String createPlaybook(Tenant inTenant, String title, List<String> controlIds) throws Exception {
        String runbookId = createRunbook(inTenant);
        return read(mockMvc.perform(in(inTenant, post("/kazan/playbooks"), jwtOf(inTenant.owner().getUser()),
                        "{\"title\":\"" + title + "\",\"controlIds\":" + quoted(controlIds) + ",\"runbookIds\":"
                                + quoted(List.of(runbookId)) + "}"))
                .andExpect(status().isCreated()).andReturn(), "$.data.id");
    }

    private List<String> listedIds(String controlId) throws Exception {
        MvcResult list = mockMvc.perform(in(tenant, get("/kazan/playbooks").param("controlId", controlId), owner,
                        null))
                .andExpect(status().isOk()).andReturn();
        return JsonPath.read(list.getResponse().getContentAsString(), "$.data[*].id");
    }

    /**
     * The control filter lists exactly the playbooks that carry out the control, in number order.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if a request fails
     */
    @Test
    @DisplayName("controlId lists exactly the playbooks that carry out the control")
    void controlFilter_listsTheLinkedPlaybooks() throws Exception {
        // Arrange: two playbooks carry out the control, a third carries out another one.
        String controlId = createControl(tenant, "Incidents are handled");
        String otherControl = createControl(tenant, "Backups are tested");
        String first = createPlaybook(tenant, "Database outage", List.of(controlId));
        String second = createPlaybook(tenant, "Data breach", List.of(controlId, otherControl));
        createPlaybook(tenant, "Lost backup", List.of(otherControl));

        // Act: the list is filtered by the control.
        List<String> listed = listedIds(controlId);

        // Assert: only the two linked playbooks are listed.
        assertThat(listed).containsExactly(first, second);
    }

    /**
     * A deleted playbook is left out of the filtered list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if a request fails
     */
    @Test
    @DisplayName("A deleted playbook is left out of the control list")
    void deletedPlaybook_isLeftOut() throws Exception {
        // Arrange: two playbooks carry out the control, one of them deleted.
        String controlId = createControl(tenant, "Incidents are handled");
        String kept = createPlaybook(tenant, "Database outage", List.of(controlId));
        String deleted = createPlaybook(tenant, "Old outage", List.of(controlId));
        mockMvc.perform(in(tenant, delete("/kazan/playbooks/" + deleted), owner, null))
                .andExpect(status().isNoContent());

        // Act: the list is filtered by the control.
        List<String> listed = listedIds(controlId);

        // Assert: only the live playbook is listed.
        assertThat(listed).containsExactly(kept);
    }

    /**
     * A control of another organization, or an unknown one, lists none of this organization's playbooks, and
     * another organization's playbooks never show here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @throws Exception if a request fails
     */
    @Test
    @DisplayName("A control of another organization lists no playbook")
    void foreignControl_listsNothing() throws Exception {
        // Arrange: the other organization has a playbook linked to its own control, and this organization has one
        // playbook of its own.
        String foreignControl = createControl(otherTenant, "Their control");
        createPlaybook(otherTenant, "Their outage", List.of(foreignControl));
        createPlaybook(tenant, "Our outage", List.of());

        // Act: this organization filters by the other organization's control and by an unknown ID.
        List<String> byForeignControl = listedIds(foreignControl);
        List<String> byUnknownControl = listedIds(UUID.randomUUID().toString());

        // Assert: nothing is listed.
        assertThat(byForeignControl).isEmpty();
        assertThat(byUnknownControl).isEmpty();
    }
}
