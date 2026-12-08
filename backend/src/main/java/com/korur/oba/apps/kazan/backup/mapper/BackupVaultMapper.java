package com.korur.oba.apps.kazan.backup.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.backup.dto.response.BackupVaultDetailResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupSource;
import com.korur.oba.apps.kazan.backup.entity.BackupVault;
import com.korur.oba.connect.azure.dto.AzureResourceId;

/**
 * Maps a checked vault id to a new followed vault, and a vault with the sources a request added to
 * its response DTO.
 *
 * The organization comes from the checked request header and the creator from the signed-in user,
 * never from a body.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR,
        uses = BackupSourceMapper.class)
public interface BackupVaultMapper {

    /**
     * Builds a new followed vault from the checked parts of a create request. It is not discovered
     * yet.
     *
     * @param organizationId the organization of the request
     * @param connectionId   the checked connection
     * @param resourceId     the resource id as entered, trimmed
     * @param vault          the parsed resource id
     * @param createdById    the signed-in user
     * @return the new vault
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", source = "organizationId")
    @Mapping(target = "connectionId", source = "connectionId")
    @Mapping(target = "resourceId", source = "resourceId")
    @Mapping(target = "subscriptionId", source = "vault.subscriptionId")
    @Mapping(target = "resourceGroup", source = "vault.resourceGroup")
    @Mapping(target = "name", source = "vault.name")
    @Mapping(target = "createdById", source = "createdById")
    @Mapping(target = "lastDiscoveredAt", ignore = true)
    @Mapping(target = "lastError", ignore = true)
    BackupVault toEntity(UUID organizationId, UUID connectionId, String resourceId, AzureResourceId vault,
                         UUID createdById);

    /**
     * Maps a vault to its detail, with the sources the request added and the storage accounts that
     * got none because they are not in the asset inventory.
     *
     * @param vault                   the vault
     * @param sourcesAdded            the sources the request added, possibly none
     * @param resourcesNotInInventory the resource ids of the storage accounts without an asset, possibly none
     * @return the detail response
     */
    @Mapping(target = "id", source = "vault.id")
    @Mapping(target = "name", source = "vault.name")
    @Mapping(target = "resourceId", source = "vault.resourceId")
    @Mapping(target = "sources", source = "sourcesAdded")
    @Mapping(target = "resourcesNotInInventory", source = "resourcesNotInInventory")
    BackupVaultDetailResponse toDetailResponse(BackupVault vault, List<BackupSource> sourcesAdded,
                                               List<String> resourcesNotInInventory);
}
