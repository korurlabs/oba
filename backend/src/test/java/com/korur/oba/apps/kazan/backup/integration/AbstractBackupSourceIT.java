package com.korur.oba.apps.kazan.backup.integration;

// 1. Framework-level
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// 3. Java SDK
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.azure.service.AzureConnectionQueryService;
import com.korur.oba.connect.azure.service.AzureResourceManagerQueryService;
import com.korur.oba.support.AbstractTenantIT;

/**
 * Base of the backup source integration tests: the application with the two connect/azure services
 * the backup sources call replaced by mocks, so no test reaches Azure and each test decides what the
 * connection and Resource Manager answer. Connections, sources and runs are inserted straight into
 * the database where a test does not exercise their create path. The hourly sync is switched off,
 * so it never calls the mocks while a test runs.
 */
@TestPropertySource(properties = "scheduling.backup-source-sync.cron=-")
abstract class AbstractBackupSourceIT extends AbstractTenantIT {

    protected static final String SOURCES_PATH = "/kazan/backup-sources";
    protected static final String RUNS_PATH = "/kazan/backup-runs";

    @MockitoBean
    protected AzureConnectionQueryService connectionQueryService;

    @MockitoBean
    protected AzureResourceManagerQueryService resourceManagerQueryService;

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
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO shrine.azure_connections (id, name, tenant_id, client_id, subject, status, organization_id)
                VALUES (?, ?, ?, ?, ?, 'CONNECTED'::shrine_azure_connection_status_enum, ?)
                """, id, "Connection " + uniqueSuffix(), UUID.randomUUID(), UUID.randomUUID(),
                "subject-" + UUID.randomUUID(), organizationId);
        return id;
    }

    /** Inserts a PENDING source of the organization on the connection and returns its id. */
    protected UUID insertSource(UUID organizationId, UUID connectionId, String name) {
        UUID id = UUID.randomUUID();
        UUID subscriptionId = UUID.randomUUID();
        String server = "srv-" + uniqueSuffix().substring(0, 8);
        jdbcTemplate.update("""
                INSERT INTO kazan.backup_sources (id, organization_id, connection_id, system, resource_id,
                    subscription_id, resource_group, server_name, name)
                VALUES (?, ?, ?, 'AZURE_POSTGRESQL_FLEXIBLE'::kazan_backup_system_enum, ?, ?, 'prod', ?, ?)
                """, id, organizationId, connectionId, resourceId(subscriptionId, server), subscriptionId, server, name);
        return id;
    }

    /** Inserts a FULL run of the source and returns its id. */
    protected UUID insertRun(UUID organizationId, UUID sourceId, String externalName, Instant completedAt) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO kazan.backup_runs (id, organization_id, source_id, external_name, kind, completed_at, synced_at)
                VALUES (?, ?, ?, ?, 'FULL'::kazan_backup_run_kind_enum, ?, ?)
                """, id, organizationId, sourceId, externalName, Timestamp.from(completedAt),
                Timestamp.from(completedAt));
        return id;
    }
}
