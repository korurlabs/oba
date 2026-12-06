package com.korur.oba.apps.kazan.backup.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.constant.BackupSourceConstant;
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.connect.azure.constant.AzureResourceManagerConstant;
import com.korur.oba.connect.azure.dto.AzurePostgresServerPayload;
import com.korur.oba.connect.azure.dto.AzureResourceId;

/**
 * Maps a checked create request to a new backup source, the server Azure reports onto a source,
 * and sources to their response DTOs.
 *
 * The organization comes from the checked request header and the creator from the signed-in user,
 * never from a body. A new source is PENDING until its first sync.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface BackupSourceMapper {

    /**
     * Builds a new, PENDING source from the checked parts of a create request.
     *
     * @param organizationId the organization of the request
     * @param connectionId   the checked connection
     * @param resourceId     the resource id as entered, trimmed
     * @param server         the parsed resource id
     * @param name           the display name, already defaulted to the server name
     * @param createdById    the signed-in user
     * @return the new source
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", source = "organizationId")
    @Mapping(target = "connectionId", source = "connectionId")
    @Mapping(target = "resourceId", source = "resourceId")
    @Mapping(target = "subscriptionId", source = "server.subscriptionId")
    @Mapping(target = "resourceGroup", source = "server.resourceGroup")
    @Mapping(target = "serverName", source = "server.name")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "createdById", source = "createdById")
    @Mapping(target = "system", constant = BackupSourceConstant.DEFAULT_SYSTEM)
    @Mapping(target = "status", constant = BackupSourceConstant.DEFAULT_STATUS)
    @Mapping(target = "retentionDays", ignore = true)
    @Mapping(target = "geoRedundant", ignore = true)
    @Mapping(target = "earliestRestoreAt", ignore = true)
    @Mapping(target = "lastBackupAt", ignore = true)
    @Mapping(target = "lastSyncedAt", ignore = true)
    @Mapping(target = "lastError", ignore = true)
    BackupSource toEntity(UUID organizationId, UUID connectionId, String resourceId, AzureResourceId server,
                          String name, UUID createdById);

    /**
     * Copies the backup settings Azure reports for the server onto the source. A null earliest
     * restore point clears the stored one, as Azure no longer reports one.
     *
     * @param source the source to update
     * @param server the server as Azure reports it
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", ignore = true)
    @Mapping(target = "connectionId", ignore = true)
    @Mapping(target = "resourceId", ignore = true)
    @Mapping(target = "subscriptionId", ignore = true)
    @Mapping(target = "resourceGroup", ignore = true)
    @Mapping(target = "serverName", ignore = true)
    @Mapping(target = "name", ignore = true)
    @Mapping(target = "createdById", ignore = true)
    @Mapping(target = "system", ignore = true)
    @Mapping(target = "status", ignore = true)
    @Mapping(target = "lastBackupAt", ignore = true)
    @Mapping(target = "lastSyncedAt", ignore = true)
    @Mapping(target = "lastError", ignore = true)
    @Mapping(target = "retentionDays", source = "backupRetentionDays")
    @Mapping(target = "geoRedundant", source = "geoRedundantBackup")
    @Mapping(target = "earliestRestoreAt", source = "earliestRestoreAt")
    void applyServer(@MappingTarget BackupSource source, AzurePostgresServerPayload server);

    /**
     * The resource id of a source's server, from its stored parts, for the Azure reads of a sync.
     *
     * @param source the source
     * @return the resource id
     */
    @Mapping(target = "subscriptionId", source = "subscriptionId")
    @Mapping(target = "resourceGroup", source = "resourceGroup")
    @Mapping(target = "provider", constant = AzureResourceManagerConstant.POSTGRES_PROVIDER)
    @Mapping(target = "resourceType", constant = AzureResourceManagerConstant.POSTGRES_FLEXIBLE_SERVERS_TYPE)
    @Mapping(target = "name", source = "serverName")
    @Mapping(target = "parentName", ignore = true)
    AzureResourceId toResourceId(BackupSource source);

    /**
     * Maps a source to its response.
     *
     * @param source         the source
     * @param connectionName the name of its Azure connection, null when unknown
     * @return the response
     */
    @Mapping(target = "id", source = "source.id")
    @Mapping(target = "name", source = "source.name")
    @Mapping(target = "connectionName", source = "connectionName")
    BackupSourceResponse toResponse(BackupSource source, String connectionName);

    /**
     * Maps sources to their responses, keeping their order.
     *
     * @param sources         the sources
     * @param connectionNames the names of the organization's connections by id
     * @return the responses
     */
    default List<BackupSourceResponse> toResponses(List<BackupSource> sources, Map<UUID, String> connectionNames) {
        return sources.stream()
                .map(source -> toResponse(source, connectionNames.get(source.getConnectionId())))
                .toList();
    }
}
