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
import com.korur.oba.apps.kazan.backup.dto.response.BackupSourceContainerSummaryResponse;
import com.korur.oba.apps.kazan.backup.entity.BackupSourceContainer;

/**
 * Maps a container a check found to a new container row of its source, and containers to the
 * summaries the source detail embeds.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface BackupSourceContainerMapper {

    /**
     * Builds a new container of a source from what a check found.
     *
     * @param organizationId the organization of the source
     * @param sourceId       the source
     * @param name           the container name in Azure
     * @param inVaultCopy    whether the vault copies the container
     * @return the new container
     */
    @Mapping(target = "id", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "updatedAt", ignore = true)
    @Mapping(target = "organizationId", source = "organizationId")
    @Mapping(target = "sourceId", source = "sourceId")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "inVaultCopy", source = "inVaultCopy")
    BackupSourceContainer toEntity(UUID organizationId, UUID sourceId, String name, boolean inVaultCopy);

    /**
     * Maps a container to the summary the source detail embeds.
     *
     * @param container the container
     * @return the summary
     */
    BackupSourceContainerSummaryResponse toSummaryResponse(BackupSourceContainer container);

    /**
     * Maps containers to their summaries, keeping their order.
     *
     * @param containers the containers
     * @return the summaries
     */
    List<BackupSourceContainerSummaryResponse> toSummaryResponses(List<BackupSourceContainer> containers);
}
