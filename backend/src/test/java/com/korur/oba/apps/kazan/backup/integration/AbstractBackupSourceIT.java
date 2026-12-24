package com.korur.oba.apps.kazan.backup.integration;

// 1. Framework-level
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.client.AzureResourceManagerClient;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Base of the backup source integration tests: the application with only the Resource Manager
 * client replaced by a mock, as in the Azure connection integration tests, so no test reaches Azure
 * and each test decides what Azure answers. The token exchange sits behind that client, so a refused
 * exchange is stubbed as the error the client would throw. The connect/azure services run for real:
 * connections and their subscriptions are rows in the database, so a create or sync passes their
 * organization, state and subscription checks only when the rows allow it. Connections,
 * subscriptions, sources and runs are inserted straight into the database where a test does not
 * exercise their create path. The hourly sync is switched off, so it never calls the mock while a
 * test runs.
 */
@TestPropertySource(properties = "scheduling.backup-source-sync.cron=-")
abstract class AbstractBackupSourceIT extends AbstractTenantIT {

    protected static final String SOURCES_PATH = "/kazan/backup-sources";
    protected static final String RUNS_PATH = "/kazan/backup-runs";

    @MockitoBean
    protected AzureResourceManagerClient azureResourceManagerClient;

    protected static String resourceId(UUID subscriptionId, String server) {
        return "/subscriptions/" + subscriptionId + "/resourceGroups/prod/providers/Microsoft.DBforPostgreSQL/"
                + "flexibleServers/" + server;
    }

    protected static String sourceBody(UUID connectionId, String resourceId, String name) {
        String nameJson = name == null ? "null" : "\"" + name + "\"";
        return "{\"connectionId\":\"" + connectionId + "\",\"resourceId\":\"" + resourceId + "\",\"name\":"
                + nameJson + "}";
    }

    /** Inserts a CONNECTED Azure connection of the organization and returns its id. */
    protected UUID insertConnection(UUID organizationId) {
        return insertConnection(organizationId, "Connection " + uniqueSuffix(), "CONNECTED");
    }

    /** Inserts an Azure connection of the organization with the name and status and returns its id. */
    protected UUID insertConnection(UUID organizationId, String name, String status) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO connect.azure_connections (id, name, tenant_id, client_id, subject, status, organization_id)
                VALUES (?, ?, ?, ?, ?, ?::shrine_azure_connection_status_enum, ?)
                """, id, name, UUID.randomUUID(), UUID.randomUUID(), "subject-" + UUID.randomUUID(), status,
                organizationId);
        return id;
    }

    /** Lists the subscription on the connection, as a successful check of the connection does. */
    protected void insertSubscription(UUID connectionId, UUID subscriptionId) {
        jdbcTemplate.update("""
                INSERT INTO connect.azure_connection_subscriptions (subscription_id, display_name, state, connection_id)
                VALUES (?, 'Production', 'Enabled', ?)
                """, subscriptionId, connectionId);
    }

    /**
     * Inserts a PENDING source of the organization on the connection and returns its id. Its
     * subscription is listed on the connection, as it was when the source was created.
     */
    protected UUID insertSource(UUID organizationId, UUID connectionId, String name) {
        UUID id = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();
        insertSubscription(connectionId, subscriptionId);
        String server = "srv-" + uniqueSuffix().substring(0, 8);
        jdbcTemplate.update("""
                INSERT INTO kazan.backup_sources (id, organization_id, connection_id, system, resource_id,
                    subscription_id, resource_group, resource_name, name)
                VALUES (?, ?, ?, 'AZURE_POSTGRESQL_FLEXIBLE'::kazan_backup_system_enum, ?, ?, 'prod', ?, ?)
                """, id, organizationId, connectionId, resourceId(subscriptionId, server), subscriptionId, server, name);
        return id;
    }

    /**
     * Puts an ACTIVE Azure PostgreSQL flexible server in the organization's asset inventory, as the
     * discovery does, so a source can follow it. The external id is the lower-cased Azure resource id.
     * An asset already in the inventory for that resource id is left as it is.
     */
    protected void insertPostgresServerAsset(UUID organizationId, String resourceId) {
        insertAsset(organizationId, "AZURE_POSTGRESQL_SERVER", resourceId, "ACTIVE");
    }

    /** Puts an ACTIVE Azure storage account in the organization's asset inventory. */
    protected void insertStorageAccountAsset(UUID organizationId, String resourceId) {
        insertAsset(organizationId, "AZURE_STORAGE_ACCOUNT", resourceId, "ACTIVE");
    }

    /**
     * Inserts a discovered Azure asset of the organization with the resource type and status. Its
     * external id is the lower-cased resource id, its resource name the last segment of that id, and its
     * subscription and resource group the segments the discovery would read from the id.
     */
    protected void insertAsset(UUID organizationId, String resourceType, String resourceId, String status) {
        String lowerCased = resourceId.trim().toLowerCase();
        String resourceName = lowerCased.substring(lowerCased.lastIndexOf('/') + 1);
        String[] segments = lowerCased.split("/");
        UUID subscriptionId = UUID.fromString(segments[2]);
        String resourceGroup = segments[4];
        jdbcTemplate.update("""
                INSERT INTO kazan.compliance_assets (id, organization_id, name, category, status, retirement_reason,
                    source, discovery_status, resource_type, external_id, resource_name, subscription_id,
                    resource_group, first_seen_at, last_seen_at)
                VALUES (?, ?, ?, 'INFRASTRUCTURE', ?::kazan_compliance_asset_status_enum,
                    CASE WHEN ? = 'RETIRED' THEN 'gone' ELSE NULL END, 'AZURE', 'NEW',
                    ?::kazan_compliance_asset_resource_type_enum, ?, ?, ?, ?, now(), now())
                ON CONFLICT (organization_id, resource_type, external_id) DO NOTHING
                """, UUID.randomUUID(), organizationId, resourceName, status, status, resourceType, lowerCased,
                resourceName, subscriptionId, resourceGroup);
    }

    /** Inserts a COMPLETED run of the source, started by the schedule, and returns its id. */
    protected UUID insertRun(UUID organizationId, UUID sourceId, String externalName, Instant finishedAt) {
        return insertRun(organizationId, sourceId, externalName, "SCHEDULED", "COMPLETED", finishedAt);
    }

    /**
     * Inserts a run of the source and returns its id. The run starts at the given moment; it finishes
     * at the same moment unless it is IN_PROGRESS.
     */
    protected UUID insertRun(UUID organizationId, UUID sourceId, String externalName, String startedBy,
                             String status, Instant startedAt) {
        UUID id = UUID.randomUUID();
        Timestamp finishedAt = Timestamp.from(startedAt);
        if ("IN_PROGRESS".equals(status)) {
            finishedAt = null;
        }
        jdbcTemplate.update("""
                INSERT INTO kazan.backup_runs (id, organization_id, source_id, external_name, started_by, status,
                    started_at, finished_at, synced_at)
                VALUES (?, ?, ?, ?, ?::kazan_backup_run_started_by_enum, ?::kazan_backup_run_status_enum, ?, ?, ?)
                """, id, organizationId, sourceId, externalName, startedBy, status, Timestamp.from(startedAt),
                finishedAt, Timestamp.from(startedAt));
        return id;
    }

    /** Inserts an Azure Backup vault of the organization on the connection and returns its id. */
    protected UUID insertVault(UUID organizationId, UUID connectionId, UUID subscriptionId, String name) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.backup_vaults (id, organization_id, connection_id, resource_id, subscription_id,
                    resource_group, name)
                VALUES (?, ?, ?, ?, ?, 'rg-backup', ?)
                """, id, organizationId, connectionId, vaultResourceId(subscriptionId, name), subscriptionId, name);
        return id;
    }

    protected static String vaultResourceId(UUID subscriptionId, String name) {
        return "/subscriptions/" + subscriptionId + "/resourceGroups/rg-backup/providers/"
                + "Microsoft.DataProtection/backupVaults/" + name;
    }

    /**
     * Inserts a PENDING storage account source of the organization on the connection, backed up by the
     * vault, and returns its id.
     */
    protected UUID insertStorageBlobSource(UUID organizationId, UUID connectionId, UUID vaultId, String name) {
        UUID id = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();
        insertSubscription(connectionId, subscriptionId);
        String account = "st" + uniqueSuffix().substring(0, 8);
        String resourceId = "/subscriptions/" + subscriptionId + "/resourceGroups/rg-data/providers/"
                + "Microsoft.Storage/storageAccounts/" + account;
        jdbcTemplate.update("""
                INSERT INTO kazan.backup_sources (id, organization_id, connection_id, system, resource_id,
                    subscription_id, resource_group, resource_name, name, vault_id, backup_instance_id)
                VALUES (?, ?, ?, 'AZURE_STORAGE_BLOB'::kazan_backup_system_enum, ?, ?, 'rg-data', ?, ?, ?, ?)
                """, id, organizationId, connectionId, resourceId, subscriptionId, account, name, vaultId,
                "/subscriptions/" + subscriptionId + "/resourceGroups/rg-backup/providers/"
                        + "Microsoft.DataProtection/backupVaults/vault/backupInstances/" + account);
        return id;
    }
}
