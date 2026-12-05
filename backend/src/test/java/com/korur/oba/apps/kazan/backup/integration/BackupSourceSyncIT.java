package com.korur.oba.apps.kazan.backup.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.response.AzureConnectionResponse;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

/**
 * Proves create, sync, delete and the two lists end to end with the Azure reads stubbed: the first
 * sync after create, the status rules, runs that are only ever added, a refusal stored as FAILING
 * with its code, the create checks and the list filters.
 */
class BackupSourceSyncIT extends AbstractBackupSourceIT {

    private Tenant tenant;
    private RequestPostProcessor admin;
    private UUID organizationId;
    private UUID connectionId;
    private UUID subscriptionId;
    private Instant now;

    @BeforeEach
    void setUp() {
        tenant = newTenant();
        admin = jwtOf(tenant.admin().getUser());
        organizationId = tenant.organization().getId();
        connectionId = insertConnection(organizationId);
        subscriptionId = UUID.randomUUID();
        now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        when(connectionQueryService.isConnected(organizationId, connectionId)).thenReturn(true);
        when(connectionQueryService.isSubscriptionListed(organizationId, connectionId, subscriptionId))
                .thenReturn(true);
        when(connectionQueryService.listConnections(organizationId)).thenReturn(List.of(new AzureConnectionResponse(
                connectionId, "Production", null, null, null, null, null, null, List.of(), null)));
    }

    private void azureAnswers(AzurePostgresServerPayload server, List<AzurePostgresBackupPayload> backups) {
        when(resourceManagerQueryService.getPostgresFlexibleServer(eq(organizationId), eq(connectionId), any()))
                .thenReturn(server);
        when(resourceManagerQueryService.listPostgresFlexibleBackups(eq(organizationId), eq(connectionId), any()))
                .thenReturn(backups);
    }

    private MvcResult create(String resourceId, String name, int expectedStatus) throws Exception {
        return mockMvc.perform(in(tenant, post(SOURCES_PATH), admin, sourceBody(connectionId, resourceId, name)))
                .andExpect(status().is(expectedStatus)).andReturn();
    }

    private MvcResult sync(UUID sourceId) throws Exception {
        return mockMvc.perform(in(tenant, post(SOURCES_PATH + "/" + sourceId + "/sync"), admin, null))
                .andExpect(status().isOk()).andReturn();
    }

    @Test
    void create_azureAnswers_syncsOnceAndAnswersHealthyWithRuns() throws Exception {
        Instant restore = now.minus(Duration.ofDays(7));
        Instant newest = now.minus(Duration.ofHours(2));
        azureAnswers(new AzurePostgresServerPayload(7, true, restore), List.of(
                new AzurePostgresBackupPayload("b_new", "Full", newest),
                new AzurePostgresBackupPayload("b_old", "Customer On-Demand", now.minus(Duration.ofHours(30)))));

        MvcResult result = create("  " + resourceId(subscriptionId, "prod-db") + " ", null, 201);

        assertThat(read(result, "$.data.name")).isEqualTo("prod-db");
        assertThat(read(result, "$.data.serverName")).isEqualTo("prod-db");
        assertThat(read(result, "$.data.resourceGroup")).isEqualTo("prod");
        assertThat(read(result, "$.data.subscriptionId")).isEqualTo(subscriptionId.toString());
        assertThat(read(result, "$.data.resourceId")).isEqualTo(resourceId(subscriptionId, "prod-db"));
        assertThat(read(result, "$.data.connectionName")).isEqualTo("Production");
        assertThat(read(result, "$.data.status")).isEqualTo("HEALTHY");
        assertThat(read(result, "$.data.retentionDays")).isEqualTo("7");
        assertThat(read(result, "$.data.geoRedundant")).isEqualTo("true");
        assertThat(Instant.parse(read(result, "$.data.lastBackupAt"))).isEqualTo(newest);
        assertThat(Instant.parse(read(result, "$.data.earliestRestoreAt"))).isEqualTo(restore);
        assertThat(read(result, "$.data.lastError")).isEqualTo("null");
        assertThat(read(result, "$.data.createdById")).isEqualTo(tenant.admin().getUser().getId().toString());

        String sourceId = read(result, "$.data.id");
        MvcResult runs = mockMvc.perform(in(tenant, get(RUNS_PATH).param("sourceId", sourceId), admin, null))
                .andExpect(status().isOk()).andReturn();
        assertThat(read(runs, "$.data.length()")).isEqualTo("2");
        assertThat(read(runs, "$.data[0].externalName")).isEqualTo("b_new");
        assertThat(read(runs, "$.data[0].kind")).isEqualTo("FULL");
        assertThat(read(runs, "$.data[1].kind")).isEqualTo("ON_DEMAND");
    }

    @Test
    void create_onlyOldBackups_answersStale() throws Exception {
        azureAnswers(new AzurePostgresServerPayload(7, false, null),
                List.of(new AzurePostgresBackupPayload("b1", "Full", now.minus(Duration.ofHours(27)))));

        MvcResult result = create(resourceId(subscriptionId, "old-db"), "Old", 201);

        assertThat(read(result, "$.data.status")).isEqualTo("STALE");
        assertThat(read(result, "$.data.name")).isEqualTo("Old");
    }

    @Test
    void create_azureRefuses_stillCreatesAndAnswersFailingWithTheCode() throws Exception {
        when(resourceManagerQueryService.getPostgresFlexibleServer(eq(organizationId), eq(connectionId), any()))
                .thenThrow(new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED));

        MvcResult result = create(resourceId(subscriptionId, "refused-db"), null, 201);

        assertThat(read(result, "$.data.status")).isEqualTo("FAILING");
        assertThat(read(result, "$.data.lastError")).isEqualTo("AZR_UPS_006");
        assertThat(read(result, "$.data.retentionDays")).isEqualTo("null");
        assertThat(read(result, "$.data.lastSyncedAt")).isNotEqualTo("null");
    }

    @Test
    void sync_keepsRunsAzureDropped_addsOnlyNewOnes_andRefusalKeepsEverything() throws Exception {
        UUID sourceId = insertSource(organizationId, connectionId, "Kept");
        insertRun(organizationId, sourceId, "dropped_by_azure", now.minus(Duration.ofDays(30)));
        Instant newest = now.minus(Duration.ofHours(1));
        azureAnswers(new AzurePostgresServerPayload(14, false, null),
                List.of(new AzurePostgresBackupPayload("fresh", "Full", newest)));

        MvcResult first = sync(sourceId);
        sync(sourceId);

        assertThat(read(first, "$.data.status")).isEqualTo("HEALTHY");
        assertThat(Instant.parse(read(first, "$.data.lastBackupAt"))).isEqualTo(newest);
        assertThat(count("SELECT count(*) FROM kazan.backup_runs WHERE source_id = ?", sourceId)).isEqualTo(2L);

        when(resourceManagerQueryService.getPostgresFlexibleServer(eq(organizationId), eq(connectionId), any()))
                .thenThrow(new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_ARM_UNREACHABLE));
        MvcResult refused = sync(sourceId);

        assertThat(read(refused, "$.data.status")).isEqualTo("FAILING");
        assertThat(read(refused, "$.data.lastError")).isEqualTo("AZR_UPS_005");
        assertThat(read(refused, "$.data.retentionDays")).isEqualTo("14");
        assertThat(Instant.parse(read(refused, "$.data.lastBackupAt"))).isEqualTo(newest);
        assertThat(count("SELECT count(*) FROM kazan.backup_runs WHERE source_id = ?", sourceId)).isEqualTo(2L);
    }

    @Test
    void create_resourceIdOfAnotherKind_answers422() throws Exception {
        MvcResult result = create("/subscriptions/" + subscriptionId
                + "/resourceGroups/prod/providers/Microsoft.Sql/servers/db", null, 422);

        assertThat(result.getResponse().getContentAsString()).contains("BKP_VAL_001");
    }

    @Test
    void create_subscriptionNotListed_answers409() throws Exception {
        MvcResult result = create(resourceId(UUID.randomUUID(), "elsewhere"), null, 409);

        assertThat(result.getResponse().getContentAsString()).contains("BKP_STA_002");
    }

    @Test
    void create_sameResourceInOtherCaseOrSameName_answers409() throws Exception {
        azureAnswers(new AzurePostgresServerPayload(7, false, null), List.of());
        create(resourceId(subscriptionId, "dup-db"), "Dup", 201);

        MvcResult sameResource = create(resourceId(subscriptionId, "dup-db").toUpperCase()
                .replace(subscriptionId.toString().toUpperCase(), subscriptionId.toString()), "Other", 409);
        MvcResult sameName = create(resourceId(subscriptionId, "other-db"), "Dup", 409);

        assertThat(sameResource.getResponse().getContentAsString()).contains("BKP_STA_003");
        assertThat(sameName.getResponse().getContentAsString()).contains("BKP_STA_004");
        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE organization_id = ?", organizationId))
                .isEqualTo(1L);
    }

    @Test
    void listSources_filtersBySearchStatusConnectionAndSystem_orderedByName() throws Exception {
        UUID beta = insertSource(organizationId, connectionId, "Beta");
        insertSource(organizationId, connectionId, "Alpha");
        jdbcTemplate.update("UPDATE kazan.backup_sources SET status = 'STALE' WHERE id = ?", beta);

        MvcResult all = mockMvc.perform(in(tenant, get(SOURCES_PATH), admin, null))
                .andExpect(status().isOk()).andReturn();
        MvcResult searched = mockMvc.perform(in(tenant, get(SOURCES_PATH).param("search", "ALP"), admin, null))
                .andExpect(status().isOk()).andReturn();
        MvcResult stale = mockMvc.perform(in(tenant, get(SOURCES_PATH).param("status", "STALE")
                        .param("connectionId", connectionId.toString())
                        .param("system", "AZURE_POSTGRESQL_FLEXIBLE"), admin, null))
                .andExpect(status().isOk()).andReturn();

        assertThat(read(all, "$.data[*].name")).isEqualTo("[\"Alpha\",\"Beta\"]");
        assertThat(read(all, "$.data[0].connectionName")).isEqualTo("Production");
        assertThat(read(searched, "$.data[*].name")).isEqualTo("[\"Alpha\"]");
        assertThat(read(stale, "$.data[*].name")).isEqualTo("[\"Beta\"]");
        mockMvc.perform(in(tenant, get(SOURCES_PATH).param("status", "BROKEN"), admin, null))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void listRuns_pagesNewestFirst_andFiltersByKindAndCompletion() throws Exception {
        UUID sourceId = insertSource(organizationId, connectionId, "Runs");
        insertRun(organizationId, sourceId, "r1", now.minus(Duration.ofDays(3)));
        insertRun(organizationId, sourceId, "r2", now.minus(Duration.ofDays(2)));
        insertRun(organizationId, sourceId, "r3", now.minus(Duration.ofDays(1)));
        jdbcTemplate.update("UPDATE kazan.backup_runs SET kind = 'ON_DEMAND' WHERE source_id = ? "
                + "AND external_name = 'r2'", sourceId);

        MvcResult firstPage = mockMvc.perform(in(tenant, get(RUNS_PATH).param("amount", "2"), admin, null))
                .andExpect(status().isOk()).andReturn();
        MvcResult window = mockMvc.perform(in(tenant, get(RUNS_PATH)
                        .param("completedFrom", now.minus(Duration.ofDays(3)).toString())
                        .param("completedTo", now.minus(Duration.ofDays(1)).toString()), admin, null))
                .andExpect(status().isOk()).andReturn();
        MvcResult onDemand = mockMvc.perform(in(tenant, get(RUNS_PATH).param("kind", "ON_DEMAND"), admin, null))
                .andExpect(status().isOk()).andReturn();

        assertThat(read(firstPage, "$.data[*].externalName")).isEqualTo("[\"r3\",\"r2\"]");
        assertThat(read(firstPage, "$.pagination.totalElements")).isEqualTo("3");
        assertThat(read(window, "$.data[*].externalName")).isEqualTo("[\"r2\",\"r1\"]");
        assertThat(read(onDemand, "$.data[*].externalName")).isEqualTo("[\"r2\"]");
        mockMvc.perform(in(tenant, get(RUNS_PATH).param("amount", "51"), admin, null))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void delete_removesTheSourceAndItsRuns() throws Exception {
        UUID sourceId = insertSource(organizationId, connectionId, "Gone");
        insertRun(organizationId, sourceId, "r1", now);

        mockMvc.perform(in(tenant, delete(SOURCES_PATH + "/" + sourceId), admin, null)).andExpect(status().isOk());

        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE id = ?", sourceId)).isZero();
        assertThat(count("SELECT count(*) FROM kazan.backup_runs WHERE source_id = ?", sourceId)).isZero();
    }
}
