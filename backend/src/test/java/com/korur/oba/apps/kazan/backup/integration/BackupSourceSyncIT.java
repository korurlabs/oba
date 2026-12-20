package com.korur.oba.apps.kazan.backup.integration;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.exception.ExceptionDomainAzureError;
import com.korur.oba.dojo.exception.internal.infrastructure.BadGatewayException;

/**
 * Proves create, sync, delete and the two lists end to end with only the Resource Manager client
 * stubbed: the first sync after create, the status rules, runs that are only ever added, a refusal
 * stored as FAILING with its code, the create checks of connect/azure and Kazan against real
 * connection and subscription rows, and the list filters.
 */
class BackupSourceSyncIT extends AbstractBackupSourceIT {

    // The Azure connection collection, whose delete a live source blocks.
    private static final String CONNECTIONS_PATH = "/azure/connections";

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
        connectionId = insertConnection(organizationId, "Production", "CONNECTED");
        subscriptionId = UUID.randomUUID();
        insertSubscription(connectionId, subscriptionId);
        now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    }

    private void azureAnswers(AzurePostgresServerPayload server, List<AzurePostgresBackupPayload> backups) {
        when(azureResourceManagerClient.getPostgresFlexibleServer(any(), any())).thenReturn(Optional.of(server));
        when(azureResourceManagerClient.listPostgresFlexibleBackups(any(), any())).thenReturn(Optional.of(backups));
    }

    private void azureRefuses(RuntimeException refusal) {
        when(azureResourceManagerClient.getPostgresFlexibleServer(any(), any())).thenThrow(refusal);
    }

    private MvcResult create(String resourceId, String name, int expectedStatus) throws Exception {
        // Only a PostgreSQL server id belongs in the inventory; the other ids prove how a bad id is refused.
        if (resourceId.contains("/flexibleServers/")) {
            insertPostgresServerAsset(organizationId, resourceId);
        }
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
        assertThat(read(result, "$.data.resourceName")).isEqualTo("prod-db");
        assertThat(read(result, "$.data.resourceGroup")).isEqualTo("prod");
        assertThat(read(result, "$.data.subscriptionId")).isEqualTo(subscriptionId.toString());
        // The source reads the asset's id, which the inventory keeps lower-cased.
        assertThat(read(result, "$.data.resourceId")).isEqualTo(resourceId(subscriptionId, "prod-db").toLowerCase());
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
        assertThat(read(runs, "$.data[0].startedBy")).isEqualTo("SCHEDULED");
        assertThat(read(runs, "$.data[0].status")).isEqualTo("COMPLETED");
        assertThat(read(runs, "$.data[1].startedBy")).isEqualTo("MANUAL");
    }

    @Test
    void create_onlyOldBackups_answersNeedsAttentionBecauseTheLastBackupIsTooOld() throws Exception {
        azureAnswers(new AzurePostgresServerPayload(7, false, null),
                List.of(new AzurePostgresBackupPayload("b1", "Full", now.minus(Duration.ofHours(27)))));

        MvcResult result = create(resourceId(subscriptionId, "old-db"), "Old", 201);

        assertThat(read(result, "$.data.status")).isEqualTo("NEEDS_ATTENTION");
        assertThat(read(result, "$.data.statusReason")).isEqualTo("LAST_BACKUP_TOO_OLD");
        assertThat(read(result, "$.data.name")).isEqualTo("Old");
    }

    @Test
    void create_azureRefuses_stillCreatesAndAnswersFailingWithTheCode() throws Exception {
        azureRefuses(new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_ARM_CREDENTIALS_REFUSED));

        MvcResult result = create(resourceId(subscriptionId, "refused-db"), null, 201);

        assertThat(read(result, "$.data.status")).isEqualTo("FAILING");
        assertThat(read(result, "$.data.lastError")).isEqualTo("AZR_UPS_006");
        assertThat(read(result, "$.data.retentionDays")).isEqualTo("null");
        assertThat(read(result, "$.data.lastSyncedAt")).isNotEqualTo("null");
    }

    @Test
    void create_tokenExchangeRefused_storesTheCodeWithEntrasAadstsCode() throws Exception {
        azureRefuses(new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_TOKEN_EXCHANGE_REFUSED,
                Map.of(AzureResourceManagerConstant.FIELD_AADSTS_CODE, "AADSTS700213")));

        MvcResult result = create(resourceId(subscriptionId, "entra-db"), null, 201);

        assertThat(read(result, "$.data.status")).isEqualTo("FAILING");
        assertThat(read(result, "$.data.lastError")).isEqualTo("AZR_UPS_009:AADSTS700213");
    }

    @Test
    void sync_connectionNoLongerConnected_storesFailingWithTheCode() throws Exception {
        UUID sourceId = insertSource(organizationId, connectionId, "Lost");
        jdbcTemplate.update("UPDATE connect.azure_connections SET status = 'FAILING' WHERE id = ?", connectionId);

        MvcResult result = sync(sourceId);

        assertThat(read(result, "$.data.status")).isEqualTo("FAILING");
        assertThat(read(result, "$.data.lastError")).isEqualTo("AZR_STA_001");
        verifyNoInteractions(azureResourceManagerClient);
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

        azureRefuses(new BadGatewayException(ExceptionDomainAzureError.UPS_AZURE_ARM_UNREACHABLE));
        MvcResult refused = sync(sourceId);

        assertThat(read(refused, "$.data.status")).isEqualTo("FAILING");
        assertThat(read(refused, "$.data.lastError")).isEqualTo("AZR_UPS_005");
        assertThat(read(refused, "$.data.retentionDays")).isEqualTo("14");
        assertThat(Instant.parse(read(refused, "$.data.lastBackupAt"))).isEqualTo(newest);
        assertThat(count("SELECT count(*) FROM kazan.backup_runs WHERE source_id = ?", sourceId)).isEqualTo(2L);
    }

    @Test
    void create_resourceIdOfAnotherKind_answers422() throws Exception {
        // An ACTIVE asset of the organization, but a storage account, not a PostgreSQL server.
        String storageAccount = "/subscriptions/" + subscriptionId
                + "/resourceGroups/prod/providers/Microsoft.Storage/storageAccounts/stdata";
        insertStorageAccountAsset(organizationId, storageAccount);

        MvcResult result = create(storageAccount, null, 422);

        assertThat(result.getResponse().getContentAsString()).contains("KAZ_VAL_089");
        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE organization_id = ?", organizationId))
                .isZero();
    }

    @Test
    void create_malformedResourceId_answers422() throws Exception {
        MvcResult result = create("not-a-resource-id", null, 422);

        // No asset of the inventory has such an id, so the asset check refuses it first.
        assertThat(result.getResponse().getContentAsString()).contains("KAZ_VAL_089");
    }

    @Test
    void create_subscriptionNotListed_answers409() throws Exception {
        MvcResult result = create(resourceId(UUID.randomUUID(), "elsewhere"), null, 409);

        assertThat(result.getResponse().getContentAsString()).contains("AZR_STA_006");
    }

    @Test
    void create_connectionNotConnected_answers409AndSavesNothing() throws Exception {
        jdbcTemplate.update("UPDATE connect.azure_connections SET status = 'FAILING' WHERE id = ?", connectionId);

        MvcResult result = create(resourceId(subscriptionId, "failing-db"), null, 409);

        assertThat(result.getResponse().getContentAsString()).contains("AZR_STA_001");
        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE organization_id = ?", organizationId))
                .isZero();
        verifyNoInteractions(azureResourceManagerClient);
    }

    @Test
    void create_sameResourceInOtherCaseOrSameName_answers409() throws Exception {
        azureAnswers(new AzurePostgresServerPayload(7, false, null), List.of());
        create(resourceId(subscriptionId, "dup-db"), "Dup", 201);

        MvcResult sameResource = create(resourceId(subscriptionId, "dup-db").toUpperCase()
                .replace(subscriptionId.toString().toUpperCase(), subscriptionId.toString()), "Other", 409);
        MvcResult sameName = create(resourceId(subscriptionId, "other-db"), "Dup", 409);

        assertThat(sameResource.getResponse().getContentAsString()).contains("KAZ_STA_024");
        assertThat(sameName.getResponse().getContentAsString()).contains("KAZ_STA_025");
        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE organization_id = ?", organizationId))
                .isEqualTo(1L);
    }

    @Test
    void listSources_filtersBySearchStatusConnectionAndSystem_orderedByName() throws Exception {
        UUID beta = insertSource(organizationId, connectionId, "Beta");
        insertSource(organizationId, connectionId, "Alpha");
        jdbcTemplate.update("UPDATE kazan.backup_sources SET status = 'NEEDS_ATTENTION' WHERE id = ?", beta);

        MvcResult all = mockMvc.perform(in(tenant, get(SOURCES_PATH), admin, null))
                .andExpect(status().isOk()).andReturn();
        MvcResult searched = mockMvc.perform(in(tenant, get(SOURCES_PATH).param("search", "ALP"), admin, null))
                .andExpect(status().isOk()).andReturn();
        MvcResult needsAttention = mockMvc.perform(in(tenant, get(SOURCES_PATH).param("status", "NEEDS_ATTENTION")
                        .param("connectionId", connectionId.toString())
                        .param("system", "AZURE_POSTGRESQL_FLEXIBLE"), admin, null))
                .andExpect(status().isOk()).andReturn();

        assertThat(read(all, "$.data[*].name")).isEqualTo("[\"Alpha\",\"Beta\"]");
        assertThat(read(searched, "$.data[*].name")).isEqualTo("[\"Alpha\"]");
        assertThat(read(needsAttention, "$.data[*].name")).isEqualTo("[\"Beta\"]");
        mockMvc.perform(in(tenant, get(SOURCES_PATH).param("status", "BROKEN"), admin, null))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    void listRuns_pagesNewestFirst_andFiltersByStarterStatusAndStartWindow() throws Exception {
        UUID sourceId = insertSource(organizationId, connectionId, "Runs");
        insertRun(organizationId, sourceId, "r1", now.minus(Duration.ofDays(3)));
        insertRun(organizationId, sourceId, "r2", now.minus(Duration.ofDays(2)));
        insertRun(organizationId, sourceId, "r3", now.minus(Duration.ofDays(1)));
        jdbcTemplate.update("UPDATE kazan.backup_runs SET started_by = 'MANUAL' WHERE source_id = ? "
                + "AND external_name = 'r2'", sourceId);
        jdbcTemplate.update("UPDATE kazan.backup_runs SET status = 'FAILED' WHERE source_id = ? "
                + "AND external_name = 'r1'", sourceId);

        MvcResult firstPage = mockMvc.perform(in(tenant, get(RUNS_PATH).param("amount", "2"), admin, null))
                .andExpect(status().isOk()).andReturn();
        MvcResult window = mockMvc.perform(in(tenant, get(RUNS_PATH)
                        .param("startedFrom", now.minus(Duration.ofDays(3)).toString())
                        .param("startedTo", now.minus(Duration.ofDays(1)).toString()), admin, null))
                .andExpect(status().isOk()).andReturn();
        MvcResult manual = mockMvc.perform(in(tenant, get(RUNS_PATH).param("startedBy", "MANUAL"), admin, null))
                .andExpect(status().isOk()).andReturn();
        MvcResult failed = mockMvc.perform(in(tenant, get(RUNS_PATH).param("status", "FAILED"), admin, null))
                .andExpect(status().isOk()).andReturn();
        MvcResult oldestFirst = mockMvc.perform(in(tenant, get(RUNS_PATH).param("sortBy", "startedAt")
                        .param("sortDirection", "asc"), admin, null))
                .andExpect(status().isOk()).andReturn();

        assertThat(read(firstPage, "$.data[*].externalName")).isEqualTo("[\"r3\",\"r2\"]");
        assertThat(read(firstPage, "$.pagination.totalElements")).isEqualTo("3");
        assertThat(read(window, "$.data[*].externalName")).isEqualTo("[\"r2\",\"r1\"]");
        assertThat(read(manual, "$.data[*].externalName")).isEqualTo("[\"r2\"]");
        assertThat(read(failed, "$.data[*].externalName")).isEqualTo("[\"r1\"]");
        assertThat(read(oldestFirst, "$.data[*].externalName")).isEqualTo("[\"r1\",\"r2\",\"r3\"]");
        mockMvc.perform(in(tenant, get(RUNS_PATH).param("amount", "51"), admin, null))
                .andExpect(status().isUnprocessableEntity());
    }

    /**
     * Purpose:
     * Proves that a source delete marks the source and only its runs deleted, and that the source list, the run list,
     * the sync and a second delete all leave the deleted source out.
     *
     * Bigger picture:
     * The rows stay so deleted evidence keeps its run reference, so every read must apply the soft-delete restriction
     * or a deleted server would reappear.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if a request fails
     */
    @Test
    void delete_marksTheSourceAndItsRunsDeleted_andEveryReadLeavesThemOut() throws Exception {
        UUID sourceId = insertSource(organizationId, connectionId, "Gone");
        insertRun(organizationId, sourceId, "r1", now);
        UUID kept = insertSource(organizationId, connectionId, "Kept");
        insertRun(organizationId, kept, "k1", now);

        mockMvc.perform(in(tenant, delete(SOURCES_PATH + "/" + sourceId), admin, null)).andExpect(status().isOk());

        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE id = ? AND deleted", sourceId))
                .isEqualTo(1L);
        assertThat(count("SELECT count(*) FROM kazan.backup_runs WHERE source_id = ? AND deleted", sourceId))
                .isEqualTo(1L);
        assertThat(count("SELECT count(*) FROM kazan.backup_runs WHERE source_id = ? AND NOT deleted", kept))
                .isEqualTo(1L);
        MvcResult sources = mockMvc.perform(in(tenant, get(SOURCES_PATH), admin, null))
                .andExpect(status().isOk()).andReturn();
        MvcResult runs = mockMvc.perform(in(tenant, get(RUNS_PATH), admin, null))
                .andExpect(status().isOk()).andReturn();
        MvcResult runsOfTheDeleted = mockMvc.perform(in(tenant, get(RUNS_PATH).param("sourceId", sourceId.toString()),
                        admin, null))
                .andExpect(status().isOk()).andReturn();
        assertThat(read(sources, "$.data[*].name")).isEqualTo("[\"Kept\"]");
        assertThat(read(runs, "$.data[*].externalName")).isEqualTo("[\"k1\"]");
        assertThat(read(runsOfTheDeleted, "$.pagination.totalElements")).isEqualTo("0");
        mockMvc.perform(in(tenant, post(SOURCES_PATH + "/" + sourceId + "/sync"), admin, null))
                .andExpect(status().isNotFound());
        mockMvc.perform(in(tenant, delete(SOURCES_PATH + "/" + sourceId), admin, null))
                .andExpect(status().isNotFound());
        verifyNoInteractions(azureResourceManagerClient);
    }

    /**
     * Purpose:
     * Proves that a connection delete answers 409 AZR_STA_002 while a live source uses it and succeeds once the
     * source is deleted, clearing the connection on the deleted row.
     *
     * Bigger picture:
     * A soft-deleted source must not block the organization from removing an Azure connection for good.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if a request fails
     */
    @Test
    void deleteConnection_answers409WhileALiveSourceUsesIt_andSucceedsOnceTheSourceIsDeleted() throws Exception {
        UUID sourceId = insertSource(organizationId, connectionId, "Uses the connection");

        mockMvc.perform(in(tenant, delete(CONNECTIONS_PATH + "/" + connectionId), admin, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error.code").value("AZR_STA_002"));
        mockMvc.perform(in(tenant, delete(SOURCES_PATH + "/" + sourceId), admin, null)).andExpect(status().isOk());
        mockMvc.perform(in(tenant, delete(CONNECTIONS_PATH + "/" + connectionId), admin, null))
                .andExpect(status().isOk());

        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE id = ? AND deleted AND connection_id IS NULL",
                sourceId)).isEqualTo(1L);
    }

    /**
     * Purpose:
     * Proves that after a delete the same server can be followed again under the same name, as a new source.
     *
     * Bigger picture:
     * The unique keys cover live sources only, so a deleted source never turns a re-follow into a wrong 409.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @throws Exception if a request fails
     */
    @Test
    void delete_freesTheNameAndTheResource_soTheServerCanBeFollowedAgain() throws Exception {
        azureAnswers(new AzurePostgresServerPayload(7, false, null), List.of());
        String first = read(create(resourceId(subscriptionId, "again-db"), "Again", 201), "$.data.id");

        mockMvc.perform(in(tenant, delete(SOURCES_PATH + "/" + first), admin, null)).andExpect(status().isOk());
        String second = read(create(resourceId(subscriptionId, "again-db"), "Again", 201), "$.data.id");

        assertThat(second).isNotEqualTo(first);
        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE organization_id = ? AND name = 'Again'",
                organizationId)).isEqualTo(2L);
    }
}
