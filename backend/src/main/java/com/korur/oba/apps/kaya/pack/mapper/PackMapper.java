package com.korur.oba.apps.kaya.pack.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.pack.dto.request.PackUpdateRequest;
import com.korur.oba.apps.kaya.pack.dto.response.PackDetailResponse;
import com.korur.oba.apps.kaya.pack.dto.response.PackRepositoryResponse;
import com.korur.oba.apps.kaya.pack.dto.response.PackResponse;
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;

/**
 * Purpose:
 * Builds the responses of a {@link Pack} and applies a {@link PackUpdateRequest} to it.
 *
 * Bigger picture:
 * Everything a pack response shows beyond the pack row is passed in, because every service that
 * reads it depends on this mapper. The folders a pack is mounted in and the repositories that
 * compose it live in the release domain, and
 * {@link com.korur.oba.apps.kaya.release.service.RepositoryPackQueryService}, which reads them,
 * builds its pack responses with this mapper. The pack's last change is the decision of its current
 * version, read through {@link com.korur.oba.apps.kaya.version.service.VersionQueryService}, which
 * depends on {@link com.korur.oba.apps.kaya.pack.service.PackQueryService}, which builds its
 * responses with this mapper. Either lookup made here would be a bean cycle, so the mapper reads
 * nothing itself.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
public class PackMapper {

    /**
     * Purpose:
     * Maps one pack with the folders it is mounted in. Its last change stays empty: only the pack
     * list shows it.
     *
     * Bigger picture:
     * The folders come from the caller, because
     * {@link com.korur.oba.apps.kaya.release.service.RepositoryPackQueryService}, which reads them,
     * builds its pack responses with this mapper.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param pack       the pack
     * @param mountPaths the distinct folders the pack is mounted in, sorted; empty for none
     * @return the pack response
     */
    public PackResponse toResponse(Pack pack, List<String> mountPaths) {
        // The pack alone, with its folders and without a last change
        return buildResponses(List.of(pack), Map.of(pack.getId(), mountPaths), Map.of()).getFirst();
    }

    /**
     * Purpose:
     * Maps packs without their folders or last change, for the services that only need the packs
     * themselves, in the given order.
     *
     * Bigger picture:
     * Used where the folders and the last change do not matter, such as the live packs that
     * {@link com.korur.oba.apps.kaya.release.service.ReleaseQueryService#countComposingRepositories}
     * walks to find a pack's descendants; {@link #toListResponses} adds both for the config list.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param packs the packs, in the order to keep
     * @return one response per pack, in the same order, with empty folders and no last change
     */
    public List<PackResponse> toResponses(List<Pack> packs) {
        // One response per pack, in the given order, with nothing from the release or version domain
        return buildResponses(packs, Map.of(), Map.of());
    }

    /**
     * Purpose:
     * Maps the pack list of the config page: every pack with the folders it is mounted in and its
     * last change, in the given order.
     *
     * Bigger picture:
     * The folders and the current versions are each read once for the whole list by the caller.
     * They are passed in because the services that read them depend on this mapper:
     * {@link com.korur.oba.apps.kaya.release.service.RepositoryPackQueryService} builds its pack
     * responses with it, and {@link com.korur.oba.apps.kaya.version.service.VersionQueryService}
     * depends on {@link com.korur.oba.apps.kaya.pack.service.PackQueryService}, which does too. The
     * current versions already carry their proposers' names.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param packs            the packs, in the order to keep
     * @param mountPathsByPack the distinct folders each pack is mounted in, sorted, by pack id; a pack
     *                         without folders may be left out
     * @param currentVersions  the current versions of the packs, by version id
     * @return one response per pack, in the same order
     */
    public List<PackResponse> toListResponses(List<Pack> packs, Map<UUID, List<String>> mountPathsByPack,
                                              Map<UUID, VersionResponse> currentVersions) {
        // One response per pack, in the given order, with its folders and its last change
        return buildResponses(packs, mountPathsByPack, currentVersions);
    }

    /**
     * Purpose:
     * Maps a pack with the folders it is mounted in and the repositories that compose it.
     *
     * Bigger picture:
     * Both come from the release domain, whose
     * {@link com.korur.oba.apps.kaya.release.service.RepositoryPackQueryService} reads them and
     * builds this response with this mapper, so they are passed in.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param pack         the pack
     * @param mountPaths   the distinct folders the pack is mounted in, sorted
     * @param repositories the repositories that compose the pack, as {@link #toRepositoryResponse} maps them
     * @return the pack detail
     */
    public PackDetailResponse toDetailResponse(Pack pack, List<String> mountPaths,
                                               List<PackRepositoryResponse> repositories) {
        return PackDetailResponse.builder()
                .id(pack.getId())
                .name(pack.getName())
                .description(pack.getDescription())
                .parentPackId(pack.getParentPackId())
                .currentVersionId(pack.getCurrentVersionId())
                .required(pack.isRequired())
                .mountPaths(mountPaths)
                .createdAt(pack.getCreatedAt())
                .updatedAt(pack.getUpdatedAt())
                .deletedAt(pack.getDeletedAt())
                .repositories(repositories)
                .build();
    }

    /**
     * Purpose:
     * Writes the name and the description as given, a null description included, so an update that
     * leaves the description out removes it. Whether the name may change is the caller's check.
     *
     * Bigger picture:
     * Called by the pack command service after its name and use checks, which then saves the pack
     * and turns a name taken in the meantime into a conflict.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param pack    the pack to change
     * @param request the new name and description
     */
    public void updateEntity(Pack pack, PackUpdateRequest request) {
        pack.setName(request.name());
        pack.setDescription(request.description());
    }

    /**
     * Purpose:
     * Maps one repository that composes a pack, with the folder it mounts the pack in and its latest
     * release.
     *
     * Bigger picture:
     * The folder and the release number come from the release domain, which builds the pack detail
     * with this mapper, so they are passed in.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param repository          the repository
     * @param rootPath            the folder the repository mounts the pack in; null at its root
     * @param latestReleaseNumber the number of the repository's latest release; null before its first
     * @return the repository row of the pack detail
     */
    public PackRepositoryResponse toRepositoryResponse(RepositoryResponse repository, String rootPath,
                                                       Integer latestReleaseNumber) {
        return PackRepositoryResponse.builder()
                .id(repository.id())
                .name(repository.name())
                .remoteUrl(repository.remoteUrl())
                .status(repository.status())
                .rootPath(rootPath)
                .latestReleaseNumber(latestReleaseNumber)
                .build();
    }

    /**
     * Purpose:
     * Builds one response per pack, in the given order, with the folders and the current version
     * already read for it.
     *
     * Bigger picture:
     * Shared by {@link #toResponse}, {@link #toResponses} and {@link #toListResponses}, so a pack looks
     * the same in every answer and only the values handed in differ.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param packs            the packs
     * @param mountPathsByPack the folders per pack id
     * @param currentVersions  the current versions per version id
     * @return one response per pack
     */
    private List<PackResponse> buildResponses(List<Pack> packs, Map<UUID, List<String>> mountPathsByPack,
                                              Map<UUID, VersionResponse> currentVersions) {
        List<PackResponse> responses = new ArrayList<>();
        // Describe every pack, in the order given.
        for (Pack pack : packs) {
            List<String> mountPaths = List.of();
            // A pack mounted in no folder, only at repository roots or nowhere, has an empty list.
            if (mountPathsByPack.containsKey(pack.getId())) {
                mountPaths = List.copyOf(mountPathsByPack.get(pack.getId()));
            }
            VersionResponse currentVersion = null;
            // A pack without an approved version has no last change.
            if (pack.getCurrentVersionId() != null) {
                currentVersion = currentVersions.get(pack.getCurrentVersionId());
            }
            PackResponse.PackResponseBuilder response = PackResponse.builder()
                    .id(pack.getId())
                    .name(pack.getName())
                    .description(pack.getDescription())
                    .parentPackId(pack.getParentPackId())
                    .currentVersionId(pack.getCurrentVersionId())
                    .required(pack.isRequired())
                    .mountPaths(mountPaths)
                    .createdAt(pack.getCreatedAt())
                    .updatedAt(pack.getUpdatedAt())
                    .deletedAt(pack.getDeletedAt());
            // The decision of the current version is the pack's last content change; a rename moves
            // updatedAt but not this.
            if (currentVersion != null) {
                response.lastChangedAt(currentVersion.decidedAt())
                        .lastChangedBy(currentVersion.proposedBy())
                        .lastChangedByName(currentVersion.proposedByName());
            }
            responses.add(response.build());
        }
        return responses;
    }
}
