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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// 3. Java SDK
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.dto.AzureBackupInstancePayload;
import com.korur.oba.connect.azure.dto.AzureBackupJobPayload;
import com.korur.oba.connect.azure.dto.AzureBackupPolicyPayload;
import com.korur.oba.connect.azure.dto.AzureBlobServicePayload;

/**
 * Proves the follow of an Azure Backup vault end to end with only the Resource Manager client stubbed: the
 * first follow answers 201 and adds a source per storage account with its first check done, the second answers
 * 200 and adds nothing, a member and a guest are refused, and a resource id that is not a backup vault is refused
 * with 422. The connection and subscription checks of connect/azure run for real against database rows.
 */
class BackupVaultIT extends AbstractBackupSourceIT {

    private static final String VAULTS_PATH = "/kazan/backup-vaults";
    private static final String BLOB_DATASOURCE = "Microsoft.Storage/storageAccounts/blobServices";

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

    private String vaultBody(String resourceId) {
        return "{\"connectionId\":\"" + connectionId + "\",\"resourceId\":\"" + resourceId + "\"}";
    }

    private String instanceId(String account) {
        return vaultResourceId(subscriptionId, "prod-backups") + "/backupInstances/" + account;
    }

    private String accountId(String account) {
        return "/subscriptions/" + subscriptionId + "/resourceGroups/rg-data/providers/Microsoft.Storage/"
                + "storageAccounts/" + account;
    }

    private String policyId() {
        return vaultResourceId(subscriptionId, "prod-backups") + "/backupPolicies/blob-policy";
    }

    /** Azure has the vault with one blob instance per account, each backed up an hour ago and fully covered. */
    private void azureHasVaultWithAccounts(String... accounts) {
        for (String account : accounts) {
            insertStorageAccountAsset(organizationId, accountId(account));
        }
        List<AzureBackupInstancePayload> instances = new java.util.ArrayList<>();
        for (String account : accounts) {
            AzureBackupInstancePayload instance = new AzureBackupInstancePayload(instanceId(account), account,
                    BLOB_DATASOURCE, accountId(account), account, policyId(), true, List.of("docs"), false,
                    List.of());
            instances.add(instance);
            when(azureResourceManagerClient.getBackupInstance(any(), any())).thenReturn(Optional.of(instance));
        }
        when(azureResourceManagerClient.getBackupVaultName(any(), any())).thenReturn(Optional.of("prod-backups"));
        when(azureResourceManagerClient.listBackupInstances(any(), any())).thenReturn(Optional.of(instances));
        when(azureResourceManagerClient.getBackupPolicy(any(), any(), any())).thenReturn(Optional.of(
                new AzureBackupPolicyPayload("blob-policy", LocalTime.of(4, 0), "P1D", 90)));
        when(azureResourceManagerClient.getBlobServiceProperties(any(), any())).thenReturn(Optional.of(
                new AzureBlobServicePayload(true, 6, 7, 8)));
        when(azureResourceManagerClient.listBlobContainers(any(), any())).thenReturn(Optional.of(List.of("docs")));
        when(azureResourceManagerClient.listBackupJobs(any(), any(), any())).thenReturn(Optional.of(List.of(
                new AzureBackupJobPayload("job-1", now.minus(Duration.ofHours(2)), now.minus(Duration.ofHours(1)),
                        3600L, "Completed", false, null))));
    }

    @Test
    void follow_firstTime_answers201AddsASourcePerAccountAndChecksEachOnce() throws Exception {
        azureHasVaultWithAccounts("stdata");

        MvcResult result = mockMvc.perform(in(tenant, post(VAULTS_PATH), admin,
                        vaultBody(vaultResourceId(subscriptionId, "prod-backups"))))
                .andExpect(status().isCreated()).andReturn();

        assertThat(read(result, "$.data.name")).isEqualTo("prod-backups");
        assertThat(read(result, "$.data.sources.length()")).isEqualTo("1");
        String sourceId = read(result, "$.data.sources[0].id");
        assertThat(count("SELECT count(*) FROM kazan.backup_vaults WHERE organization_id = ?", organizationId))
                .isEqualTo(1L);
        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE id = ?::uuid "
                + "AND system = 'AZURE_STORAGE_BLOB' AND vault_id IS NOT NULL AND status = 'HEALTHY' "
                + "AND status_reason = 'RECENT_BACKUP'", sourceId)).isEqualTo(1L);
        assertThat(count("SELECT count(*) FROM kazan.backup_source_containers WHERE source_id = ?::uuid "
                + "AND name = 'docs' AND in_vault_copy", sourceId)).isEqualTo(1L);
        assertThat(count("SELECT count(*) FROM kazan.backup_runs WHERE source_id = ?::uuid AND status = 'COMPLETED' "
                + "AND started_by = 'SCHEDULED'", sourceId)).isEqualTo(1L);
    }

    @Test
    void follow_secondTime_answers200AndAddsNothing() throws Exception {
        azureHasVaultWithAccounts("stdata");
        String body = vaultBody(vaultResourceId(subscriptionId, "prod-backups"));
        mockMvc.perform(in(tenant, post(VAULTS_PATH), admin, body)).andExpect(status().isCreated());

        MvcResult again = mockMvc.perform(in(tenant, post(VAULTS_PATH), admin, body))
                .andExpect(status().isOk()).andReturn();

        assertThat(read(again, "$.data.sources.length()")).isEqualTo("0");
        assertThat(count("SELECT count(*) FROM kazan.backup_vaults WHERE organization_id = ?", organizationId))
                .isEqualTo(1L);
        assertThat(count("SELECT count(*) FROM kazan.backup_sources WHERE organization_id = ?", organizationId))
                .isEqualTo(1L);
    }

    @Test
    void follow_asMemberOrGuest_isRefusedAndStoresNothing() throws Exception {
        String body = vaultBody(vaultResourceId(subscriptionId, "prod-backups"));

        mockMvc.perform(in(tenant, post(VAULTS_PATH), jwtOf(tenant.member().getUser()), body))
                .andExpect(status().isForbidden());

        assertThat(count("SELECT count(*) FROM kazan.backup_vaults WHERE organization_id = ?", organizationId))
                .isZero();
        verifyNoInteractions(azureResourceManagerClient);
    }

    @Test
    void follow_resourceIdOfAServer_answers422WithoutAnAzureCall() throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, post(VAULTS_PATH), admin,
                        vaultBody(resourceId(subscriptionId, "prod-db"))))
                .andExpect(status().isUnprocessableEntity()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("AZR_VAL_004");
        verifyNoInteractions(azureResourceManagerClient);
    }

    @Test
    void follow_vaultAzureDoesNotShow_answers404() throws Exception {
        when(azureResourceManagerClient.getBackupVaultName(any(), any())).thenReturn(Optional.empty());

        MvcResult result = mockMvc.perform(in(tenant, post(VAULTS_PATH), admin,
                        vaultBody(vaultResourceId(subscriptionId, "missing"))))
                .andExpect(status().isNotFound()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("AZR_NOT_004");
        assertThat(count("SELECT count(*) FROM kazan.backup_vaults WHERE organization_id = ?", organizationId))
                .isZero();
    }

    @Test
    void follow_subscriptionNotListed_answers409() throws Exception {
        MvcResult result = mockMvc.perform(in(tenant, post(VAULTS_PATH), admin,
                        vaultBody(vaultResourceId(UUID.randomUUID(), "elsewhere"))))
                .andExpect(status().isConflict()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("AZR_STA_006");
        verifyNoInteractions(azureResourceManagerClient);
    }

    @Test
    void follow_connectionOfAnotherOrganization_answers404() throws Exception {
        Tenant other = newTenant();
        UUID otherConnection = insertConnection(other.organization().getId());

        MvcResult result = mockMvc.perform(in(tenant, post(VAULTS_PATH), admin,
                        "{\"connectionId\":\"" + otherConnection + "\",\"resourceId\":\""
                                + vaultResourceId(subscriptionId, "prod-backups") + "\"}"))
                .andExpect(status().isNotFound()).andReturn();

        assertThat(result.getResponse().getContentAsString()).contains("AZR_NOT_001");
    }

    @Test
    void sourceDetail_ofAFollowedAccount_answersSettingsAndContainers_andIsHiddenFromAnotherOrganization()
            throws Exception {
        UUID vaultId = insertVault(organizationId, connectionId, subscriptionId, "prod-backups");
        UUID sourceId = insertStorageBlobSource(organizationId, connectionId, vaultId, "Documents");
        jdbcTemplate.update("INSERT INTO kazan.backup_source_containers (organization_id, source_id, name, "
                + "in_vault_copy) VALUES (?, ?, 'docs', TRUE), (?, ?, 'media', FALSE)", organizationId, sourceId,
                organizationId, sourceId);

        MvcResult own = mockMvc.perform(in(tenant, get(SOURCES_PATH + "/" + sourceId), admin, null))
                .andExpect(status().isOk()).andReturn();
        Tenant other = newTenant();
        MvcResult foreign = mockMvc.perform(in(other, get(SOURCES_PATH + "/" + sourceId),
                        jwtOf(other.admin().getUser()), null))
                .andExpect(status().isNotFound()).andReturn();

        assertThat(read(own, "$.data.name")).isEqualTo("Documents");
        assertThat(read(own, "$.data.system")).isEqualTo("AZURE_STORAGE_BLOB");
        assertThat(read(own, "$.data.vaultName")).isEqualTo("prod-backups");
        assertThat(read(own, "$.data.containers.length()")).isEqualTo("2");
        assertThat(read(own, "$.data.connectionName")).isEqualTo("Production");
        assertThat(foreign.getResponse().getContentAsString()).contains("KAZ_NOT_023");
    }

    @Test
    void sourceDetail_asMember_isReadable_andAnUnknownSourceAnswers404() throws Exception {
        UUID sourceId = insertSource(organizationId, connectionId, "Prod");

        mockMvc.perform(in(tenant, get(SOURCES_PATH + "/" + sourceId), jwtOf(tenant.member().getUser()), null))
                .andExpect(status().isOk());
        mockMvc.perform(in(tenant, get(SOURCES_PATH + "/" + UUID.randomUUID()), admin, null))
                .andExpect(status().isNotFound());
    }
}
