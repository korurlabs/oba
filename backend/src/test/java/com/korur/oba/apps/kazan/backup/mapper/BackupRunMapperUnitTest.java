package com.korur.oba.apps.kazan.backup.mapper;

// 1. Framework-level
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.response.BackupRunResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.enums.BackupRunKind;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;

class BackupRunMapperUnitTest {

    private final BackupRunMapper mapper = new BackupRunMapperImpl();

    @Test
    void toEntity_andToResponse_carryTheBackup() {
        UUID organizationId = UUID.randomUUID();
        UUID sourceId = UUID.randomUUID();
        Instant completedAt = Instant.parse("2026-12-05T03:10:00Z");
        Instant syncedAt = Instant.parse("2026-12-05T04:15:00Z");

        BackupRun run = mapper.toEntity(new AzurePostgresBackupPayload("backup_1", "Full", completedAt),
                organizationId, sourceId, syncedAt);
        UUID id = UUID.randomUUID();
        run.setId(id);
        BackupRunResponse response = mapper.toResponse(run);

        assertThat(run.getOrganizationId()).isEqualTo(organizationId);
        assertThat(response).isEqualTo(new BackupRunResponse(id, sourceId, "backup_1", BackupRunKind.FULL,
                completedAt, syncedAt));
    }

    @ParameterizedTest
    @CsvSource(value = {
            "Full, FULL",
            "full, FULL",
            "Customer On-Demand, ON_DEMAND",
            "customer on-demand, ON_DEMAND",
            "Incremental, OTHER",
            "NULL, OTHER"
    }, nullValues = "NULL")
    void toKind_mapsAzureTypes(String backupType, BackupRunKind kind) {
        assertThat(mapper.toKind(backupType)).isEqualTo(kind);
    }
}
