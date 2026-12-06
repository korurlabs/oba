package com.korur.oba.apps.kazan.backup.mapper;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.enums.BackupSourceStatus;
import com.korur.oba.apps.kazan.backup.enums.BackupSystem;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;

class BackupSourceMapperUnitTest {

    private final BackupSourceMapper mapper = new BackupSourceMapperImpl();

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();
    private final UUID subscriptionId = UUID.randomUUID();

    private AzureResourceId server() {
        return new AzureResourceId(subscriptionId, "prod", "microsoft.dbforpostgresql", "FlexibleServers", "prod-db",
                null);
    }

    @Test
    void toEntity_buildsPendingSourceFromCheckedParts() {
        UUID userId = UUID.randomUUID();

        BackupSource source = mapper.toEntity(organizationId, connectionId, "/subscriptions/x", server(), "Prod",
                userId);

        assertThat(source.getId()).isNull();
        assertThat(source.getOrganizationId()).isEqualTo(organizationId);
        assertThat(source.getConnectionId()).isEqualTo(connectionId);
        assertThat(source.getResourceId()).isEqualTo("/subscriptions/x");
        assertThat(source.getSubscriptionId()).isEqualTo(subscriptionId);
        assertThat(source.getResourceGroup()).isEqualTo("prod");
        assertThat(source.getServerName()).isEqualTo("prod-db");
        assertThat(source.getName()).isEqualTo("Prod");
        assertThat(source.getCreatedById()).isEqualTo(userId);
        assertThat(source.getSystem()).isEqualTo(BackupSystem.AZURE_POSTGRESQL_FLEXIBLE);
        assertThat(source.getStatus()).isEqualTo(BackupSourceStatus.PENDING);
        assertThat(source.getRetentionDays()).isNull();
        assertThat(source.getGeoRedundant()).isNull();
        assertThat(source.getLastSyncedAt()).isNull();
    }

    @Test
    void applyServer_copiesBackupSettingsOnly() {
        BackupSource source = mapper.toEntity(organizationId, connectionId, "/r", server(), "Prod", null);
        Instant restore = Instant.parse("2026-11-28T04:12:00Z");

        mapper.applyServer(source, new AzurePostgresServerPayload(14, true, restore));

        assertThat(source.getRetentionDays()).isEqualTo(14);
        assertThat(source.getGeoRedundant()).isTrue();
        assertThat(source.getEarliestRestoreAt()).isEqualTo(restore);
        assertThat(source.getName()).isEqualTo("Prod");
        assertThat(source.getStatus()).isEqualTo(BackupSourceStatus.PENDING);
    }

    @Test
    void toResourceId_usesStoredPartsWithCanonicalProviderAndType() {
        BackupSource source = mapper.toEntity(organizationId, connectionId, "/r", server(), "Prod", null);

        AzureResourceId resource = mapper.toResourceId(source);

        assertThat(resource).isEqualTo(new AzureResourceId(subscriptionId, "prod", "Microsoft.DBforPostgreSQL",
                "flexibleServers", "prod-db", null));
    }

    @Test
    void toResponses_carryEveryColumnAndTheConnectionName() {
        BackupSource source = mapper.toEntity(organizationId, connectionId, "/r", server(), "Prod", null);
        UUID id = UUID.randomUUID();
        source.setId(id);
        source.setLastError("AZR_UPS_006");
        source.setStatus(BackupSourceStatus.FAILING);

        List<BackupSourceResponse> responses = mapper.toResponses(List.of(source), Map.of(connectionId, "Production"));

        assertThat(responses).singleElement().satisfies(response -> {
            assertThat(response.id()).isEqualTo(id);
            assertThat(response.connectionId()).isEqualTo(connectionId);
            assertThat(response.connectionName()).isEqualTo("Production");
            assertThat(response.name()).isEqualTo("Prod");
            assertThat(response.serverName()).isEqualTo("prod-db");
            assertThat(response.subscriptionId()).isEqualTo(subscriptionId);
            assertThat(response.status()).isEqualTo(BackupSourceStatus.FAILING);
            assertThat(response.lastError()).isEqualTo("AZR_UPS_006");
            assertThat(response.retentionDays()).isNull();
        });
    }

    @Test
    void toResponses_unknownConnection_leavesNameNull() {
        BackupSource source = mapper.toEntity(organizationId, connectionId, "/r", server(), "Prod", null);

        assertThat(mapper.toResponses(List.of(source), Map.of()).get(0).connectionName()).isNull();
    }
}
