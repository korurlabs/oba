package com.korur.oba.apps.kazan.backup.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.response.BackupRunResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupRun;
import com.korur.oba.apps.kazan.backup.enums.BackupRunKind;
import com.korur.oba.connect.azure.dto.AzurePostgresBackupPayload;

/**
 * Maps a backup Azure reports to a new run of a source, and runs to their response DTOs.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface BackupRunMapper {

    /**
     * Builds a new run from a backup Azure reports.
     *
     * @param backup         the backup as Azure reports it
     * @param organizationId the organization of the source
     * @param sourceId       the source
     * @param syncedAt       when this sync saw the backup
     * @return the new run
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", source = "organizationId")
    @Mapping(target = "sourceId", source = "sourceId")
    @Mapping(target = "syncedAt", source = "syncedAt")
    @Mapping(target = "externalName", source = "backup.name")
    @Mapping(target = "completedAt", source = "backup.completedAt")
    @Mapping(target = "kind", source = "backup.backupType")
    BackupRun toEntity(AzurePostgresBackupPayload backup, UUID organizationId, UUID sourceId, Instant syncedAt);

    /**
     * Maps a run to its response.
     *
     * @param run the run
     * @return the response
     */
    BackupRunResponse toResponse(BackupRun run);

    /**
     * The kind of an Azure backup type.
     *
     * @param backupType the backup type Azure reports
     * @return the kind
     */
    default BackupRunKind toKind(String backupType) {
        return BackupRunKind.fromAzureBackupType(backupType);
    }
}
