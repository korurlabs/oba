package com.korur.oba.apps.kazan.backup.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * Proves that an admin of organization A can neither list, sync nor delete the sources and runs of
 * organization B, nor create a source on B's connection. The connection checks run for real against
 * the rows of B's CONNECTED connection and its listed subscription; only Azure is mocked.
 */
class BackupSourceOrganizationIsolationIT extends AbstractBackupSourceIT {

    private Tenant tenantA;
    private RequestPostProcessor adminA;
    private UUID connectionB;
    private UUID subscriptionB;
    private UUID sourceB;

    @BeforeEach
    void setUpTwoOrganizations() {
        tenantA = newTenant();
        adminA = jwtOf(tenantA.admin().getUser());
        insertSource(tenantA.organization().getId(), insertConnection(tenantA.organization().getId()), "A source");

        Tenant tenantB = newTenant();
        connectionB = insertConnection(tenantB.organization().getId());
        subscriptionB = UUID.randomUUID();
        insertSubscription(connectionB, subscriptionB);
        sourceB = insertSource(tenantB.organization().getId(), connectionB, "B source");
        insertRun(tenantB.organization().getId(), sourceB, "b_backup", Instant.now());
    }

    @Test
    void listSources_showsOnlyOwnOrganization_evenFilteredByTheOtherConnection() throws Exception {
        MvcResult all = mockMvc.perform(in(tenantA, get(SOURCES_PATH), adminA, null))
                .andExpect(status().isOk()).andReturn();
        MvcResult filtered = mockMvc.perform(in(tenantA, get(SOURCES_PATH).param("connectionId",
                        connectionB.toString()), adminA, null))
                .andExpect(status().isOk()).andReturn();

        assertThat(read(all, "$.data.length()")).isEqualTo("1");
        assertThat(read(all, "$.data[0].name")).isEqualTo("A source");
        assertThat(read(filtered, "$.data.length()")).isEqualTo("0");
    }

    @Test
    void listRuns_ofTheOtherOrganizationsSource_isEmpty() throws Exception {
        MvcResult result = mockMvc.perform(in(tenantA, get(RUNS_PATH).param("sourceId", sourceB.toString()),
                        adminA, null))
                .andExpect(status().isOk()).andReturn();

        assertThat(read(result, "$.data.length()")).isEqualTo("0");
        assertThat(read(result, "$.pagination.totalElements")).isEqualTo("0");
    }

    @Test
    void detail_ofTheOtherOrganizationsSource_answers404() throws Exception {
        MvcResult result = mockMvc.perform(in(tenantA, get(SOURCES_PATH + "/" + sourceB), adminA, null))
                .andExpect(status().isNotFound()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("KAZ_NOT_023");
        verifyNoInteractions(azureResourceManagerClient);
    }

    @Test
    void syncAndDelete_ofTheOtherOrganizationsSource_answer404AndChangeNothing() throws Exception {
        MvcResult sync = mockMvc.perform(in(tenantA, post(SOURCES_PATH + "/" + sourceB + "/sync"), adminA, null))
                .andExpect(status().isNotFound()).andReturn();
        MvcResult remove = mockMvc.perform(in(tenantA, delete(SOURCES_PATH + "/" + sourceB), adminA, null))
                .andExpect(status().isNotFound()).andReturn();

        assertThat(sync.getResponse().getContentAsString()).contains("KAZ_NOT_023");
        assertThat(remove.getResponse().getContentAsString()).contains("KAZ_NOT_023");
        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE id = ? AND last_synced_at IS NULL "
                + "AND NOT deleted", sourceB)).isEqualTo(1L);
        assertThat(count("SELECT count(*) FROM kazan.backup_runs WHERE source_id = ? AND NOT deleted", sourceB))
                .isEqualTo(1L);
        verifyNoInteractions(azureResourceManagerClient);
    }

    @Test
    void create_onTheOtherOrganizationsConnection_answers404AndSavesNothing() throws Exception {
        // A holds a valid asset for the server, so only the foreign connection can refuse the request.
        String stolen = resourceId(subscriptionB, "stolen");
        insertPostgresServerAsset(tenantA.organization().getId(), stolen);
        // B's connection is CONNECTED and lists the subscription, yet in A it does not exist.
        MvcResult result = mockMvc.perform(in(tenantA, post(SOURCES_PATH), adminA,
                        sourceBody(connectionB, stolen, null)))
                .andExpect(status().isNotFound()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("AZR_NOT_001");
        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE connection_id = ?", connectionB))
                .isEqualTo(1L);
        verifyNoInteractions(azureResourceManagerClient);
    }
}
