package com.korur.oba.apps.skills.pack.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.pack.dto.request.PackUpdateRequest;
import com.korur.oba.apps.skills.pack.dto.response.PackDetailResponse;
import com.korur.oba.apps.skills.pack.dto.response.PackRepositoryResponse;
import com.korur.oba.apps.skills.pack.dto.response.PackResponse;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.version.entity.Version;

/**
 * Purpose:
 * Builds the responses of a {@link Pack} and applies a {@link PackUpdateRequest} to it.
 *
 * Bigger picture:
 * The folders a pack is mounted in and the repositories that compose it live in the release domain,
 * and {@link com.korur.oba.apps.skills.release.service.RepositoryPackQueryService}, which reads them,
 * builds its pack responses with this mapper. The pack's last change is the decision of its current
 * version, read through {@link com.korur.oba.apps.skills.version.service.VersionQueryService}, which
 * depends on {@link com.korur.oba.apps.skills.pack.service.PackQueryService}, which builds its
 * responses with this mapper. Either lookup made here would be a bean cycle, so the folders, the
 * repositories and the current versions are passed in. The proposers' names are read here, through
 * {@link SkillsUserQueryService}, which depends on no Skills mapper; a person who left keeps their name.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class PackMapper {

    private final SkillsUserQueryService skillsUserQueryService;

    /**
     * Purpose:
     * Maps one pack with the folders it is mounted in. Its last change stays empty: only the pack
     * list shows it.
     *
     * Bigger picture:
     * The folders come from the caller, because
     * {@link com.korur.oba.apps.skills.release.service.RepositoryPackQueryService}, which reads them,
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
        return buildResponses(List.of(pack), Map.of(pack.getId(), mountPaths), Map.of(), Map.of()).getFirst();
    }

    /**
     * Purpose:
     * Maps packs without their folders or last change, for the services that only need the packs
     * themselves, in the given order.
     *
     * Bigger picture:
     * Used where the folders and the last change do not matter, such as the live packs that
     * {@link com.korur.oba.apps.skills.release.service.ReleaseQueryService#countComposingRepositories}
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
        return buildResponses(packs, Map.of(), Map.of(), Map.of());
    }

    /**
     * Purpose:
     * Maps the pack list of the config page: every pack with the folders it is mounted in and its
     * last change, in the given order.
     *
     * Bigger picture:
     * The folders and the current versions are each read once for the whole list by the caller.
     * They are passed in because the services that read them depend on this mapper:
     * {@link com.korur.oba.apps.skills.release.service.RepositoryPackQueryService} builds its pack
     * responses with it, and {@link com.korur.oba.apps.skills.version.service.VersionQueryService}
     * depends on {@link com.korur.oba.apps.skills.pack.service.PackQueryService}, which does too. The
     * proposers of the current versions are named here in one lookup, in the organization the
     * versions store: every pack of the list belongs to one organization.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param packs            the packs, in the order to keep
     * @param mountPathsByPack the distinct folders each pack is mounted in, sorted, by pack id; a pack
     *                         without folders may be left out
     * @param currentVersions  the current versions of the packs, all of one organization; may be empty
     * @return one response per pack, in the same order
     */
    public List<PackResponse> toListResponses(List<Pack> packs, Map<UUID, List<String>> mountPathsByPack,
                                              List<Version> currentVersions) {
        // The current versions by id, so each pack finds its own
        Map<UUID, Version> versionsById = selectVersionsById(currentVersions);

        // The person who proposed every current version, each once
        Set<UUID> proposers = selectProposers(currentVersions);

        // Their display names in one lookup, in the versions' organization; a person who left keeps theirs
        Map<UUID, String> proposerNames = findProposerNames(currentVersions, proposers);

        // One response per pack, in the given order, with its folders and its last change
        return buildResponses(packs, mountPathsByPack, versionsById, proposerNames);
    }

    /**
     * Purpose:
     * Maps a pack with the folders it is mounted in and the repositories that compose it.
     *
     * Bigger picture:
     * Both come from the release domain, whose
     * {@link com.korur.oba.apps.skills.release.service.RepositoryPackQueryService} reads them and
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
     * Files the current versions by id, so each pack finds the version it points at.
     *
     * Bigger picture:
     * The first step of {@link #toListResponses}; {@link #buildResponses} looks each pack's current
     * version up here.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param currentVersions the current versions of the list
     * @return the version per version id
     */
    private Map<UUID, Version> selectVersionsById(List<Version> currentVersions) {
        Map<UUID, Version> versionsById = new HashMap<>();
        // File every version under its id.
        for (Version version : currentVersions) {
            versionsById.put(version.getId(), version);
        }
        return versionsById;
    }

    /**
     * Purpose:
     * Picks the proposer of every current version, each person once, so they are named in one lookup.
     *
     * Bigger picture:
     * The second step of {@link #toListResponses}: the people it picks are named by
     * {@link #findProposerNames}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param currentVersions the current versions of the list
     * @return the proposer ids
     */
    private Set<UUID> selectProposers(List<Version> currentVersions) {
        Set<UUID> proposers = new LinkedHashSet<>();
        // Every version has exactly one proposer.
        for (Version version : currentVersions) {
            proposers.add(version.getProposedBy());
        }
        return proposers;
    }

    /**
     * Purpose:
     * Reads the display names of the proposers in the organization the versions belong to, deleted
     * users included, so a pack keeps naming who made its last change after that person left.
     *
     * Bigger picture:
     * The third step of {@link #toListResponses}. It takes the organization from the versions it
     * names; a list without current versions has no organization to take and no proposer to name.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param currentVersions the current versions, all of one organization
     * @param proposers       their proposers, each once
     * @return the display name per proposer; empty for an empty list
     */
    private Map<UUID, String> findProposerNames(List<Version> currentVersions, Set<UUID> proposers) {
        // A list without current versions has no proposers and no organization to name them in.
        if (currentVersions.isEmpty()) {
            return Map.of();
        }
        // Every pack of the list belongs to the same organization, so the first version names it.
        return skillsUserQueryService.getDisplayNamesIncludingDeleted(currentVersions.getFirst().getOrganizationId(),
                proposers);
    }

    /**
     * Purpose:
     * Builds one response per pack, in the given order, with the folders, the current version and its
     * proposer's name already read for it.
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
     * @param proposerNames    the display names per proposer id
     * @return one response per pack
     */
    private List<PackResponse> buildResponses(List<Pack> packs, Map<UUID, List<String>> mountPathsByPack,
                                              Map<UUID, Version> currentVersions, Map<UUID, String> proposerNames) {
        List<PackResponse> responses = new ArrayList<>();
        // Describe every pack, in the order given.
        for (Pack pack : packs) {
            List<String> mountPaths = List.of();
            // A pack mounted in no folder, only at repository roots or nowhere, has an empty list.
            if (mountPathsByPack.containsKey(pack.getId())) {
                mountPaths = List.copyOf(mountPathsByPack.get(pack.getId()));
            }
            Version currentVersion = null;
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
                response.lastChangedAt(currentVersion.getDecidedAt())
                        .lastChangedBy(currentVersion.getProposedBy())
                        .lastChangedByName(proposerNames.get(currentVersion.getProposedBy()));
            }
            responses.add(response.build());
        }
        return responses;
    }
}
