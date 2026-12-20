package com.korur.oba.apps.kaya.release.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.kaya.pack.dto.response.PackDetailResponse;
import com.korur.oba.apps.kaya.pack.dto.response.PackRepositoryResponse;
import com.korur.oba.apps.kaya.pack.dto.response.PackResponse;
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.pack.mapper.PackMapper;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.release.constant.service.ReleaseServiceLogConstant;
import com.korur.oba.apps.kaya.release.dto.internal.PackMountInternal;
import com.korur.oba.apps.kaya.release.dto.response.RepositoryPackEntryResponse;
import com.korur.oba.apps.kaya.release.dto.response.RepositoryPackResponse;
import com.korur.oba.apps.kaya.release.entity.Release;
import com.korur.oba.apps.kaya.release.entity.RepositoryPack;
import com.korur.oba.apps.kaya.release.mapper.ReleaseMapper;
import com.korur.oba.apps.kaya.release.repository.ReleaseRepository;
import com.korur.oba.apps.kaya.release.repository.RepositoryPackRepository;
import com.korur.oba.apps.kaya.release.service.ReleaseQueryService;
import com.korur.oba.apps.kaya.release.service.RepositoryPackQueryService;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;
import com.korur.oba.apps.kaya.version.service.VersionQueryService;

/**
 * Implements {@link RepositoryPackQueryService} over the repository-pack table, limited to the
 * organization of the repository.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RepositoryPackQueryServiceImpl implements RepositoryPackQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(RepositoryPackQueryServiceImpl.class);

    private final RepositoryPackRepository repositoryPackRepository;
    private final ReleaseRepository releaseRepository;
    private final PackQueryService packQueryService;
    private final VersionQueryService versionQueryService;
    private final ReleaseQueryService releaseQueryService;
    private final RepositoryQueryService repositoryQueryService;
    private final ReleaseMapper releaseMapper;
    private final PackMapper packMapper;
    private final LoggingService loggingService;

    @Override
    public List<PackResponse> getPacksWithMountPaths(UUID organizationId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.LISTING_PACKS_WITH_MOUNTS, organizationId);
        // The live packs of the organization, by name.
        List<Pack> packs = packQueryService.getLiveEntities(organizationId);
        // The folders each pack is mounted in, across the organization's repositories.
        Map<UUID, List<String>> mountPaths = findMountPaths(organizationId);
        // The current version of every pack with its proposer's name, read once for the list: its
        // decision is the pack's last change.
        Map<UUID, VersionResponse> currentVersions = versionQueryService.getVersionResponsesByIds(organizationId,
                selectCurrentVersions(packs));
        // Put every pack together with its folders and its last change.
        List<PackResponse> responses = packMapper.toListResponses(packs, mountPaths, currentVersions);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.PACKS_WITH_MOUNTS_LISTED,
                responses.size(), organizationId, currentVersions.size());
        return responses;
    }

    /**
     * Purpose:
     * Reads the folders every pack is mounted in, in any repository of the organization.
     *
     * Bigger picture:
     * The folders live in the repository-pack table of this domain, so they are read here and
     * passed to {@link PackMapper}, which reads no repository.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization
     * @return the distinct folders per pack id, sorted; a pack mounted in no folder is left out
     */
    private Map<UUID, List<String>> findMountPaths(UUID organizationId) {
        List<UUID> repositoryIds = new ArrayList<>();
        // Every repository of the organization may mount a pack in a folder.
        for (RepositoryResponse repository : repositoryQueryService.getRepositories(organizationId)) {
            repositoryIds.add(repository.id());
        }
        Map<UUID, Set<String>> folders = new HashMap<>();
        // An organization without repositories mounts nothing, and an empty id list is not queried.
        if (!repositoryIds.isEmpty()) {
            // Collect each pack's folders once each, sorted.
            for (RepositoryPack row : repositoryPackRepository.findByRepositoryIdInAndRootPathIsNotNullOrderByRootPathAsc(
                    repositoryIds)) {
                Set<String> packFolders = folders.get(row.getPackId());
                // The first folder of a pack opens its set.
                if (packFolders == null) {
                    packFolders = new TreeSet<>();
                    folders.put(row.getPackId(), packFolders);
                }
                packFolders.add(row.getRootPath());
            }
        }
        Map<UUID, List<String>> mountPaths = new HashMap<>();
        // Hand each pack's folders on as a list, in their sorted order.
        for (Map.Entry<UUID, Set<String>> packFolders : folders.entrySet()) {
            mountPaths.put(packFolders.getKey(), new ArrayList<>(packFolders.getValue()));
        }
        return mountPaths;
    }

    /**
     * Purpose:
     * Picks the current version of every pack that has one.
     *
     * Bigger picture:
     * A step of {@link #getPacksWithMountPaths}, so the current versions of the whole list are read in
     * one call to
     * {@link com.korur.oba.apps.kaya.version.service.VersionQueryService#getVersionResponsesByIds}.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param packs the packs of the list
     * @return the current version ids
     */
    private Set<UUID> selectCurrentVersions(List<Pack> packs) {
        Set<UUID> currentVersions = new LinkedHashSet<>();
        // Look at every pack of the list.
        for (Pack pack : packs) {
            // A pack without an approved version has no current version yet.
            if (pack.getCurrentVersionId() != null) {
                currentVersions.add(pack.getCurrentVersionId());
            }
        }
        return currentVersions;
    }

    @Override
    public PackDetailResponse getPackWithRepositories(UUID organizationId, UUID packId) {
        // Resolving the pack first gives the 404 for one of another organization.
        Pack pack = packQueryService.getEntityById(organizationId, packId);
        // Every active repository composes a required pack whether it lists it or not.
        Set<UUID> composingIds = new HashSet<>(pack.isRequired()
                ? releaseQueryService.getActiveRepositoryIds(organizationId)
                : repositoryPackRepository.findRepositoryIdsByPackId(packId));
        List<RepositoryResponse> organizationRepositories = repositoryQueryService.getRepositories(organizationId);
        Map<UUID, String> folderByRepository = new HashMap<>();
        if (!organizationRepositories.isEmpty()) {
            List<UUID> organizationRepositoryIds = organizationRepositories.stream().map(RepositoryResponse::id).toList();
            for (RepositoryPack row : repositoryPackRepository.findByRepositoryIdInAndRootPathIsNotNullOrderByRootPathAsc(
                    organizationRepositoryIds)) {
                if (row.getPackId().equals(packId)) {
                    folderByRepository.put(row.getRepositoryId(), row.getRootPath());
                }
            }
        }
        // Filtering the organization's own list, already by name, keeps any other organization's
        // repository out even if a row names one.
        List<PackRepositoryResponse> repositories = organizationRepositories.stream()
                .filter(repository -> composingIds.contains(repository.id()))
                .map(repository -> packMapper.toRepositoryResponse(repository, folderByRepository.get(repository.id()),
                        releaseRepository.findFirstByRepositoryIdOrderByNumberDesc(repository.id())
                                .map(Release::getNumber)
                                .orElse(null)))
                .toList();
        return packMapper.toDetailResponse(pack, new ArrayList<>(new TreeSet<>(folderByRepository.values())), repositories);
    }

    @Override
    public RepositoryPackResponse getPacks(UUID organizationId, UUID repositoryId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.LISTING_PACKS, repositoryId, organizationId);
        List<RepositoryPackEntryResponse> packs = getComposedPacks(organizationId, getMounts(organizationId, repositoryId));
        return releaseMapper.toPackResponse(repositoryId, packs,
                releaseRepository.findFirstByRepositoryIdOrderByNumberDesc(repositoryId).orElse(null));
    }

    @Override
    public List<RepositoryPackEntryResponse> getComposedPacks(UUID organizationId, List<PackMountInternal> mounts) {
        // Required packs first, as they are composed whatever the list says; a required pack the
        // list also names is shown once, with the folder the list gives it.
        Map<UUID, String> composed = new LinkedHashMap<>();
        packQueryService.getRequiredPackIds(organizationId).forEach(packId -> composed.put(packId, null));
        mounts.forEach(mount -> composed.put(mount.packId(), mount.rootPath()));
        Set<UUID> packIds = new LinkedHashSet<>(composed.keySet());
        Map<UUID, Pack> packsById = packQueryService.getEntitiesByIds(organizationId, packIds).stream()
                .collect(Collectors.toMap(Pack::getId, Function.identity()));
        return composed.entrySet().stream()
                .filter(entry -> packsById.containsKey(entry.getKey()))
                .map(entry -> releaseMapper.toPackEntry(packsById.get(entry.getKey()), entry.getValue()))
                .toList();
    }

    @Override
    public List<PackMountInternal> getMounts(UUID organizationId, UUID repositoryId) {
        // Resolving the repository first gives the 404 for one of another organization.
        repositoryQueryService.getEntityById(organizationId, repositoryId);
        return repositoryPackRepository.findByRepositoryIdOrderByPositionAsc(repositoryId).stream()
                .map(row -> new PackMountInternal(row.getPackId(), row.getRootPath()))
                .toList();
    }

    @Override
    public List<UUID> getRepositoryIdsOfPack(UUID organizationId, UUID packId) {
        // Resolving the pack first gives the 404 for one of another organization.
        Pack pack = packQueryService.getEntityById(organizationId, packId);
        // Every active repository composes a required pack whether it lists it or not, so a new
        // version of one reaches them all, as an approval of that version does.
        if (pack.isRequired()) {
            return releaseQueryService.getActiveRepositoryIds(organizationId);
        }
        return repositoryPackRepository.findRepositoryIdsByPackId(packId);
    }
}
