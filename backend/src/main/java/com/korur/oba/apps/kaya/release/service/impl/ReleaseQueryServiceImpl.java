package com.korur.oba.apps.kaya.release.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.apps.kaya.pack.dto.response.PackResponse;
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.release.constant.ReleaseConstant;
import com.korur.oba.apps.kaya.release.constant.service.ReleaseServiceLogConstant;
import com.korur.oba.apps.kaya.release.dto.internal.CompositionInternal;
import com.korur.oba.apps.kaya.release.dto.request.ReleaseQueryRequest;
import com.korur.oba.apps.kaya.release.dto.response.EffectiveItemResponse;
import com.korur.oba.apps.kaya.release.dto.response.EffectiveOverrideResponse;
import com.korur.oba.apps.kaya.release.dto.response.ReleaseDetailResponse;
import com.korur.oba.apps.kaya.release.dto.response.ReleaseResponse;
import com.korur.oba.apps.kaya.release.entity.Release;
import com.korur.oba.apps.kaya.release.entity.RepositoryPack;
import com.korur.oba.apps.kaya.release.enums.ItemLock;
import com.korur.oba.apps.kaya.release.enums.OverrideStatus;
import com.korur.oba.apps.kaya.release.helper.Composer;
import com.korur.oba.apps.kaya.release.mapper.ReleaseMapper;
import com.korur.oba.apps.kaya.release.repository.ReleaseRepository;
import com.korur.oba.apps.kaya.release.repository.RepositoryPackRepository;
import com.korur.oba.apps.kaya.release.service.ReleaseQueryService;
import com.korur.oba.apps.kaya.render.dto.embedded.RenderedFile;
import com.korur.oba.apps.kaya.render.enums.EntityKind;
import com.korur.oba.apps.kaya.render.enums.FileMode;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.entity.Repository;
import com.korur.oba.apps.kaya.repository.enums.RepositoryStatus;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.signing.dto.embedded.SignedManifest;
import com.korur.oba.apps.kaya.signing.helper.SignedManifestWriter;
import com.korur.oba.apps.kaya.validation.dto.embedded.Violation;
import com.korur.oba.apps.kaya.validation.dto.internal.MountCandidateInternal;
import com.korur.oba.apps.kaya.validation.enums.ViolationRule;
import com.korur.oba.apps.kaya.validation.helper.PathRules;
import com.korur.oba.apps.kaya.validation.service.ValidationQueryService;
import com.korur.oba.apps.kaya.version.dto.embedded.ItemSource;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;
import com.korur.oba.apps.kaya.version.entity.ItemOverride;
import com.korur.oba.apps.kaya.version.entity.Version;
import com.korur.oba.apps.kaya.version.service.ItemOverrideQueryService;
import com.korur.oba.apps.kaya.version.service.VersionQueryService;

/**
 * Implements {@link ReleaseQueryService} over the release and repository-pack tables; previews and
 * checks compose through {@link com.korur.oba.apps.kaya.release.helper.Composer} and write nothing.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReleaseQueryServiceImpl implements ReleaseQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ReleaseQueryServiceImpl.class);

    private final ReleaseRepository releaseRepository;
    private final RepositoryPackRepository repositoryPackRepository;
    private final Composer composer;
    private final RepositoryQueryService repositoryQueryService;
    private final PackQueryService packQueryService;
    private final ValidationQueryService validationQueryService;
    private final VersionQueryService versionQueryService;
    private final ItemOverrideQueryService itemOverrideQueryService;
    private final ReleaseMapper releaseMapper;
    private final LoggingService loggingService;
    private final SortResolver sortResolver;

    @Override
    public Page<ReleaseResponse> getReleases(UUID organizationId, UUID repositoryId, ReleaseQueryRequest request) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.LISTING_RELEASES,
                repositoryId, organizationId, request);
        repositoryQueryService.getEntityById(organizationId, repositoryId);
        Pageable pageable = sortResolver.toPageable(request);
        Page<Release> releases = releaseRepository.findByRepositoryId(repositoryId, pageable);
        // The cause of every release of the page, read once for the whole page.
        List<ReleaseResponse> responses = getReleaseResponses(organizationId, releases.getContent());
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.RELEASES_LISTED,
                responses.size(), releases.getTotalElements(), repositoryId, organizationId);
        return new PageImpl<>(responses, releases.getPageable(), releases.getTotalElements());
    }

    @Override
    public List<ReleaseResponse> getReleaseResponses(UUID organizationId, List<Release> releases) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.BUILDING_RELEASE_RESPONSES,
                releases.size(), organizationId);
        // The cause version of every release with its proposer's name, read once for the page.
        Map<UUID, VersionResponse> causeVersions = versionQueryService.getVersionResponsesByIds(organizationId,
                selectCauseVersions(releases));
        // The packs of those versions, deleted ones included so an old release still names its pack.
        List<Pack> causePacks = packQueryService.getEntitiesByIds(organizationId, selectCausePacks(causeVersions.values()));
        // Put each release together with its cause.
        List<ReleaseResponse> responses = buildReleaseResponses(releases, causeVersions, causePacks);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.RELEASE_RESPONSES_BUILT,
                responses.size(), causeVersions.size(), causePacks.size());
        return responses;
    }

    @Override
    public ReleaseDetailResponse getRelease(UUID organizationId, UUID repositoryId, int number) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.READING_RELEASE,
                number, repositoryId, organizationId);
        return releaseMapper.toDetailResponse(getEntityByNumber(organizationId, repositoryId, number));
    }

    @Override
    public Optional<Release> findLatest(UUID organizationId, UUID repositoryId) {
        repositoryQueryService.getEntityById(organizationId, repositoryId);
        return releaseRepository.findFirstByRepositoryIdOrderByNumberDesc(repositoryId);
    }

    @Override
    public Release getEntityByNumber(UUID organizationId, UUID repositoryId, int number) {
        repositoryQueryService.getEntityById(organizationId, repositoryId);
        return releaseRepository.findByRepositoryIdAndNumber(repositoryId, number).orElseThrow(() -> {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.RELEASE_NOT_FOUND,
                    number, repositoryId, organizationId);
            return new NotFoundException(ExceptionDomainKayaError.NOT_VERSIONED_RESOURCE_FOUND,
                    Map.of(ReleaseConstant.FIELD_REPOSITORY_ID, repositoryId.toString(), ReleaseConstant.FIELD_RELEASE, number));
        });
    }

    @Override
    public Optional<Release> findByNumber(UUID organizationId, UUID repositoryId, int number) {
        repositoryQueryService.getEntityById(organizationId, repositoryId);
        return releaseRepository.findByRepositoryIdAndNumber(repositoryId, number);
    }

    @Override
    public Release getEntityById(UUID organizationId, UUID releaseId) {
        Optional<Release> release = releaseRepository.findById(releaseId);
        if (release.isEmpty() || !repositoryIdsOf(organizationId).contains(release.get().getRepositoryId())) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.RELEASE_ID_NOT_FOUND,
                    releaseId, organizationId);
            throw new NotFoundException(ExceptionDomainKayaError.NOT_VERSIONED_RESOURCE_FOUND,
                    Map.of(ReleaseConstant.FIELD_RELEASE_ID, releaseId.toString()));
        }
        return release.get();
    }

    @Override
    public boolean isDelivered(UUID organizationId, String sha256) {
        List<UUID> repositoryIds = repositoryIdsOf(organizationId);
        return !repositoryIds.isEmpty() && releaseRepository.existsDeliveringSha256(repositoryIds, sha256);
    }

    @Override
    public String toCanonicalJson(UUID organizationId, Release release) {
        Repository repository = repositoryQueryService.getEntityById(organizationId, release.getRepositoryId());
        SignedManifest manifest = releaseMapper.toSignedManifest(organizationId.toString(), repository.getRemoteUrl(),
                release.getNumber(), SignedManifestWriter.formatCreatedAt(release.getCreatedAt()), release.getManifest());
        return SignedManifestWriter.toCanonicalJson(manifest);
    }

    @Override
    public CompositionInternal previewComposition(UUID organizationId, UUID repositoryId, Map<UUID, UUID> versionIdsByOwner) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.COMPOSING,
                repositoryId, organizationId, versionIdsByOwner.size());
        return composer.compose(organizationId, repositoryId, versionIdsByOwner);
    }

    @Override
    public List<UUID> getComposingRepositoryIds(UUID organizationId, Version version) {
        return getComposingRepositoryIds(organizationId, version.getPackId());
    }

    @Override
    public List<UUID> getComposingRepositoryIds(UUID organizationId, UUID packId) {
        Set<UUID> reaching = new LinkedHashSet<>();
        reaching.add(packQueryService.getEntityById(organizationId, packId).getId());
        reaching.addAll(packQueryService.getDescendantIds(organizationId, packId));
        boolean required = packQueryService.getEntitiesByIds(organizationId, reaching).stream()
                .anyMatch(pack -> pack.isRequired());
        if (required) {
            return getActiveRepositoryIds(organizationId);
        }
        return repositoryPackRepository.findRepositoryIdsByPackIdIn(reaching);
    }

    @Override
    public Map<UUID, Integer> countComposingRepositories(UUID organizationId, Collection<UUID> packIds) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.COUNTING_COMPOSING_REPOSITORIES,
                packIds.size(), organizationId);
        // The packs asked about, deleted ones included, as the count of a single pack reads them.
        List<Pack> packs = packQueryService.getEntitiesByIds(organizationId, packIds);
        // Every live pack of the organization in one query, so the descendants are walked in memory.
        List<PackResponse> livePacks = packQueryService.getPacks(organizationId);
        // Which packs each pack reaches: itself and every live pack below it.
        Map<UUID, Set<UUID>> reachedPacks = buildReachedPacks(packs, livePacks);
        // The packs that reach a required pack, which every active repository composes.
        Set<UUID> packsReachingRequired = selectPacksReachingRequired(packs, livePacks, reachedPacks);
        // The repositories that list each reached pack, read for all the packs in one query.
        Map<UUID, Set<UUID>> repositoriesByPack = findRepositoriesByPack(reachedPacks);
        // The active repositories, read only when some pack reaches a required one.
        int activeRepositoryCount = countActiveRepositories(organizationId, packsReachingRequired);
        // Count the repositories of each pack.
        Map<UUID, Integer> counts = buildRepositoryCounts(reachedPacks, packsReachingRequired, repositoriesByPack,
                activeRepositoryCount);
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.COMPOSING_REPOSITORIES_COUNTED,
                counts.size(), organizationId, packsReachingRequired.size());
        return counts;
    }

    @Override
    public List<Violation> validateVersion(UUID organizationId, Version version) {
        Map<UUID, UUID> replaced = Map.of(version.getPackId(), version.getId());
        List<Violation> violations = new ArrayList<>();
        for (UUID repositoryId : getComposingRepositoryIds(organizationId, version)) {
            CompositionInternal composition = composer.compose(organizationId, repositoryId, replaced);
            violations.addAll(validationQueryService.validateComposition(composition.toCandidate()));
        }
        violations.addAll(getLockViolations(organizationId, version.getPackId(),
                versionQueryService.render(organizationId, version).stream().map(RenderedFile::path).toList()));
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.VERSION_CHECKED,
                version.getId(), organizationId, violations.size());
        return violations;
    }

    @Override
    public List<Violation> getLockViolations(UUID organizationId, UUID packId, Collection<String> paths) {
        List<Pack> chain = packQueryService.getChain(organizationId, packId);
        Set<String> items = paths.stream().map(PathRules::itemOf).collect(Collectors.toCollection(LinkedHashSet::new));
        List<Violation> violations = new ArrayList<>();
        for (Pack ancestor : chain.subList(0, chain.size() - 1)) {
            boolean required = ancestor.isRequired();
            Set<String> given = currentItems(organizationId, ancestor);
            for (String item : items) {
                if (given.contains(item) && PathRules.isLocked(item, required)) {
                    violations.add(Composer.lockViolation(null, item, ancestor, required, packId));
                }
            }
        }
        if (!violations.isEmpty()) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.ITEMS_LOCKED,
                    packId, organizationId, violations.size());
        }
        return violations;
    }

    @Override
    public List<Violation> getChainViolations(UUID organizationId, UUID packId) {
        List<UUID> packIds = new ArrayList<>();
        packIds.add(packQueryService.getEntityById(organizationId, packId).getId());
        packIds.addAll(packQueryService.getDescendantIds(organizationId, packId));
        Map<UUID, Pack> packs = packQueryService.getEntitiesByIds(organizationId, packIds).stream()
                .collect(Collectors.toMap(Pack::getId, Function.identity()));
        List<Violation> violations = new ArrayList<>();
        for (UUID id : packIds) {
            Pack pack = packs.get(id);
            if (pack.getCurrentVersionId() == null) {
                continue;
            }
            Map<String, ItemSource> inherited = itemOverrideQueryService.getInheritedSources(organizationId, id);
            List<ItemOverride> overrides = itemOverrideQueryService.getEntitiesByVersionId(organizationId, pack.getCurrentVersionId());
            for (ItemOverride override : overrides) {
                if (!inherited.containsKey(override.getPath())) {
                    violations.add(new Violation(override.getPath(), ViolationRule.OVERRIDE_BASE_MISSING,
                            String.format(ReleaseConstant.OVERRIDE_BASE_MISSING_MESSAGE, pack.getName(), override.getPath()),
                            null, List.of(id)));
                }
            }
            violations.addAll(getLockViolations(organizationId, id, currentItems(organizationId, pack)));
        }
        if (!violations.isEmpty()) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.CHAIN_VIOLATIONS,
                    packId, organizationId, violations.size());
        }
        return violations;
    }

    @Override
    public List<Violation> getRuleScopeViolations(UUID organizationId, UUID packId, String path, FileMode mode, byte[] content) {
        Pack pack = packQueryService.getEntityById(organizationId, packId);
        List<Violation> violations = new ArrayList<>();
        for (String folder : repositoryPackRepository.findRootPathsByPackId(packId)) {
            Composer.ruleScopeViolation(null, new MountCandidateInternal(packId, pack.getName(), folder), path, mode, content)
                    .ifPresent(violations::add);
        }
        if (!violations.isEmpty()) {
            loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.MOUNT_RULE_UNSCOPED,
                    path, packId, organizationId, violations.size());
        }
        return violations;
    }

    @Override
    public List<Violation> getLockedOverrides(UUID organizationId, UUID packId) {
        Pack pack = packQueryService.getEntityById(organizationId, packId);
        Set<String> given = currentItems(organizationId, pack);
        List<Violation> violations = new ArrayList<>();
        if (given.isEmpty()) {
            return violations;
        }
        List<UUID> descendantIds = packQueryService.getDescendantIds(organizationId, packId);
        // Derived from the items themselves, not from the recorded overrides: a record is written only
        // when a descendant saves its version, so a path the pack gained after a descendant already
        // held it has no record and would otherwise let the pack become required over it.
        List<Pack> descendants = packQueryService.getEntitiesByIds(organizationId, descendantIds).stream()
                .sorted(Comparator.comparing((Pack descendant) -> descendantIds.indexOf(descendant.getId())))
                .toList();
        for (Pack descendant : descendants) {
            for (String item : new TreeSet<>(currentItems(organizationId, descendant))) {
                if (given.contains(item)) {
                    violations.add(Composer.lockViolation(null, item, pack, true, descendant.getId()));
                }
            }
        }
        return violations;
    }

    @Override
    public List<EffectiveItemResponse> getEffective(UUID organizationId, UUID packId, UUID versionId, boolean inherited) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.READING_EFFECTIVE,
                packId, versionId, organizationId, inherited);
        Pack pack = packQueryService.getEntityById(organizationId, packId);
        Version version = ownVersion(organizationId, pack, versionId);
        List<Pack> chain = packQueryService.getChain(organizationId, packId);

        // The ancestors root first, so a nearer ancestor replaces a farther one per item.
        Map<String, InheritedItem> nearest = new TreeMap<>();
        Map<String, ItemLock> locks = new HashMap<>();
        for (Pack ancestor : chain.subList(0, chain.size() - 1)) {
            if (ancestor.getCurrentVersionId() == null) {
                continue;
            }
            Version current = versionQueryService.getEntityById(organizationId, ancestor.getCurrentVersionId());
            boolean required = ancestor.isRequired();
            itemsOf(versionQueryService.render(organizationId, current)).forEach((item, files) -> {
                nearest.put(item, new InheritedItem(ancestor.getId(), current.getId(), kindOf(item, files)));
                if (PathRules.isLocked(item, required)) {
                    locks.merge(item, required ? ItemLock.REQUIRED : ItemLock.GUARDRAIL,
                            (first, second) -> first == ItemLock.REQUIRED ? first : second);
                }
            });
        }

        Map<String, List<RenderedFile>> own = itemsOf(versionQueryService.render(organizationId, version));
        Map<String, ItemOverride> recorded = new HashMap<>();
        if (version != null) {
            itemOverrideQueryService.getEntitiesByVersionId(organizationId, version.getId())
                    .forEach(override -> recorded.put(override.getPath(), override));
        }
        List<EffectiveItemResponse> items = new ArrayList<>();
        own.forEach((item, files) -> items.add(releaseMapper.toEffectiveItem(item, kindOf(item, files), pack.getId(),
                version.getId(), true, locks.get(item),
                overrideOf(organizationId, item, nearest.get(item), recorded.get(item)))));
        if (inherited) {
            nearest.forEach((item, source) -> {
                if (!own.containsKey(item)) {
                    items.add(releaseMapper.toEffectiveItem(item, source.kind(), source.packId(), source.versionId(), false,
                            locks.get(item), null));
                }
            });
        }
        items.sort(Comparator.comparing(EffectiveItemResponse::path));
        return items;
    }

    /** An item an ancestor's current version gives, with what it is stored as. */
    private record InheritedItem(UUID packId, UUID versionId, EntityKind kind) {
    }

    /**
     * The version of the pack the effective view reads: the named one, which must belong to the
     * pack, else the pack's current version; null for a pack without versions.
     */
    private Version ownVersion(UUID organizationId, Pack pack, UUID versionId) {
        if (versionId == null) {
            return pack.getCurrentVersionId() == null
                    ? null
                    : versionQueryService.getEntityById(organizationId, pack.getCurrentVersionId());
        }
        Version version = versionQueryService.getEntityById(organizationId, versionId);
        if (!pack.getId().equals(version.getPackId())) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.VERSION_NOT_OF_PACK,
                    versionId, pack.getId(), organizationId);
            throw new NotFoundException(ExceptionDomainKayaError.NOT_VERSIONED_RESOURCE_FOUND,
                    Map.of(ReleaseConstant.FIELD_VERSION_ID, versionId.toString()));
        }
        return version;
    }

    /**
     * The override an own item makes: none when no ancestor gives the item and no record exists;
     * PARENT_REMOVED when only the record is left; otherwise CURRENT exactly when the nearest
     * ancestor's current item equals the item at the recorded base.
     */
    private EffectiveOverrideResponse overrideOf(UUID organizationId, String item, InheritedItem parent,
                                                 ItemOverride recorded) {
        if (parent == null && recorded == null) {
            return null;
        }
        UUID baseVersionId = recorded == null ? null : recorded.getBaseVersionId();
        UUID basePackId = recorded == null ? parent.packId() : recorded.getBasePackId();
        Integer baseItemVersion = baseVersionId == null
                ? null
                : itemOverrideQueryService.getItemNumber(organizationId, baseVersionId, item);
        if (parent == null) {
            return releaseMapper.toEffectiveOverride(basePackId, baseVersionId, baseItemVersion, null, null,
                    OverrideStatus.PARENT_REMOVED);
        }
        Integer parentItemVersion = itemOverrideQueryService.getItemNumber(organizationId, parent.versionId(), item);
        OverrideStatus status = baseVersionId != null
                && itemOverrideQueryService.isItemUnchanged(organizationId, baseVersionId, parent.versionId(), item)
                ? OverrideStatus.CURRENT
                : OverrideStatus.PARENT_UPDATED;
        return releaseMapper.toEffectiveOverride(basePackId, baseVersionId, baseItemVersion, parent.versionId(),
                parentItemVersion, status);
    }

    /** The files of a version by item, items sorted. */
    private static Map<String, List<RenderedFile>> itemsOf(List<RenderedFile> files) {
        Map<String, List<RenderedFile>> items = new TreeMap<>();
        for (RenderedFile file : files) {
            items.computeIfAbsent(PathRules.itemOf(file.path()), item -> new ArrayList<>()).add(file);
        }
        return items;
    }

    /** A skill directory is a skill; any other item is what its one file is stored as. */
    private static EntityKind kindOf(String item, List<RenderedFile> files) {
        if (!item.equals(files.get(0).path())) {
            return EntityKind.SKILL;
        }
        return files.get(0).entityKind();
    }

    /** The items of a pack's current version, as {@link PathRules#itemOf} gives them; empty without one. */
    private Set<String> currentItems(UUID organizationId, Pack pack) {
        if (pack.getCurrentVersionId() == null) {
            return Set.of();
        }
        Version current = versionQueryService.getEntityById(organizationId, pack.getCurrentVersionId());
        return versionQueryService.render(organizationId, current).stream()
                .map(file -> PathRules.itemOf(file.path()))
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    @Override
    public List<UUID> getActiveRepositoryIds(UUID organizationId) {
        return repositoryQueryService.getRepositories(organizationId).stream()
                .filter(repository -> repository.status() == RepositoryStatus.ACTIVE)
                .map(RepositoryResponse::id)
                // The order PostgreSQL gives uuids, which the text form keeps and UUID.compareTo
                // does not: release locks are taken in this order wherever several are taken, so
                // two callers never wait on each other.
                .sorted(Comparator.comparing(UUID::toString))
                .toList();
    }

    private List<UUID> repositoryIdsOf(UUID organizationId) {
        return repositoryQueryService.getRepositories(organizationId).stream().map(RepositoryResponse::id).toList();
    }

    /**
     * Picks the cause version of every release, each once, so they are read in one query.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param releases the releases of the page
     * @return the cause version ids
     */
    private Set<UUID> selectCauseVersions(List<Release> releases) {
        Set<UUID> causeVersions = new LinkedHashSet<>();
        // Every release rests on exactly one cause version.
        for (Release release : releases) {
            causeVersions.add(release.getCauseVersionId());
        }
        return causeVersions;
    }

    /**
     * Picks the pack of every cause version, each once, so they are read in one query.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param causeVersions the cause versions of the page
     * @return the pack ids
     */
    private Set<UUID> selectCausePacks(Collection<VersionResponse> causeVersions) {
        Set<UUID> causePacks = new LinkedHashSet<>();
        // Every version belongs to exactly one pack.
        for (VersionResponse version : causeVersions) {
            causePacks.add(version.packId());
        }
        return causePacks;
    }

    /**
     * Maps every release and adds what its cause version records.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param releases      the releases of the page
     * @param causeVersions their cause versions per version id, with their proposers' names
     * @param causePacks    the packs of those versions
     * @return one response per release, in the order given
     */
    private List<ReleaseResponse> buildReleaseResponses(List<Release> releases, Map<UUID, VersionResponse> causeVersions,
                                                        List<Pack> causePacks) {
        Map<UUID, String> packNames = new HashMap<>();
        // Note the name of every cause pack, so each release finds its pack's name.
        for (Pack pack : causePacks) {
            packNames.put(pack.getId(), pack.getName());
        }
        List<ReleaseResponse> responses = new ArrayList<>();
        // Describe every release of the page, in the same order.
        for (Release release : releases) {
            ReleaseResponse response = releaseMapper.toResponse(release);
            VersionResponse cause = causeVersions.get(release.getCauseVersionId());
            // The cause version always exists, since a version is never deleted; the check keeps a
            // missing one from failing the whole page.
            if (cause != null) {
                response = response.withCause(cause.packId(), packNames.get(cause.packId()), cause.number(),
                        cause.proposedBy(), cause.proposedByName());
            }
            responses.add(response);
        }
        return responses;
    }

    /**
     * Works out, for every pack asked about, the packs it reaches: itself and every live pack
     * below it, walked as {@link PackQueryService#getDescendantIds} walks them but over packs
     * already in memory.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param packs     the packs asked about
     * @param livePacks every live pack of the organization
     * @return the reached pack ids per pack id
     */
    private Map<UUID, Set<UUID>> buildReachedPacks(List<Pack> packs, List<PackResponse> livePacks) {
        Map<UUID, List<UUID>> childrenByParent = new HashMap<>();
        // File every live pack under its parent.
        for (PackResponse livePack : livePacks) {
            // A pack without a parent is a top pack and sits under no other pack.
            if (livePack.parentPackId() != null) {
                List<UUID> children = childrenByParent.get(livePack.parentPackId());
                // The first child of a parent opens that parent's list.
                if (children == null) {
                    children = new ArrayList<>();
                    childrenByParent.put(livePack.parentPackId(), children);
                }
                children.add(livePack.id());
            }
        }
        Map<UUID, Set<UUID>> reachedPacks = new HashMap<>();
        // Walk down level by level; a pack already reached is not walked again, so a loop in
        // the parent links cannot keep the walk going.
        for (Pack pack : packs) {
            Set<UUID> reached = new LinkedHashSet<>();
            reached.add(pack.getId());
            List<UUID> level = List.of(pack.getId());
            // Go one level deeper until a level has no children left.
            while (!level.isEmpty()) {
                List<UUID> next = new ArrayList<>();
                // Look at the children of every pack on this level.
                for (UUID parent : level) {
                    List<UUID> children = childrenByParent.get(parent);
                    // A pack without children ends its branch here.
                    if (children != null) {
                        // A child is walked further only the first time it is reached.
                        for (UUID child : children) {
                            if (reached.add(child)) {
                                next.add(child);
                            }
                        }
                    }
                }
                level = next;
            }
            reachedPacks.put(pack.getId(), reached);
        }
        return reachedPacks;
    }

    /**
     * Picks the packs whose reach holds a required pack: every active repository composes those.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param packs        the packs asked about, whose own flag counts even when deleted
     * @param livePacks    every live pack of the organization
     * @param reachedPacks the reached pack ids per pack id
     * @return the ids of the packs that reach a required pack
     */
    private Set<UUID> selectPacksReachingRequired(List<Pack> packs, List<PackResponse> livePacks,
                                                  Map<UUID, Set<UUID>> reachedPacks) {
        Set<UUID> requiredPacks = new HashSet<>();
        // Note every live pack that is required.
        for (PackResponse livePack : livePacks) {
            if (livePack.required()) {
                requiredPacks.add(livePack.id());
            }
        }
        // A pack asked about counts too, since a deleted one is missing from the live packs.
        for (Pack pack : packs) {
            if (pack.isRequired()) {
                requiredPacks.add(pack.getId());
            }
        }
        Set<UUID> packsReachingRequired = new HashSet<>();
        // Look at the reach of every pack asked about.
        for (Map.Entry<UUID, Set<UUID>> entry : reachedPacks.entrySet()) {
            // One required pack anywhere in the reach is enough.
            for (UUID reached : entry.getValue()) {
                if (requiredPacks.contains(reached)) {
                    packsReachingRequired.add(entry.getKey());
                }
            }
        }
        return packsReachingRequired;
    }

    /**
     * Reads, in one query, which repositories list each reached pack.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param reachedPacks the reached pack ids per pack id
     * @return the repository ids per listed pack id; a pack no repository lists has no entry
     */
    private Map<UUID, Set<UUID>> findRepositoriesByPack(Map<UUID, Set<UUID>> reachedPacks) {
        Set<UUID> allReached = new HashSet<>();
        // Gather every reached pack once, so their rows are read in one query.
        for (Set<UUID> reached : reachedPacks.values()) {
            allReached.addAll(reached);
        }
        Map<UUID, Set<UUID>> repositoriesByPack = new HashMap<>();
        // No pack asked about means no row to read.
        if (allReached.isEmpty()) {
            return repositoriesByPack;
        }
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.READING_PACK_MOUNTS, allReached.size());
        List<RepositoryPack> rows = repositoryPackRepository.findByPackIdIn(allReached);
        // File each repository under the pack its row lists.
        for (RepositoryPack row : rows) {
            Set<UUID> repositories = repositoriesByPack.get(row.getPackId());
            // The first row of a pack opens that pack's set.
            if (repositories == null) {
                repositories = new HashSet<>();
                repositoriesByPack.put(row.getPackId(), repositories);
            }
            repositories.add(row.getRepositoryId());
        }
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.PACK_MOUNTS_READ, rows.size(),
                allReached.size());
        return repositoriesByPack;
    }

    /**
     * Counts the active repositories, which compose every pack that reaches a required pack.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId        the organization
     * @param packsReachingRequired the packs that reach a required pack
     * @return the number of active repositories; 0 without reading when no pack reaches a required one
     */
    private int countActiveRepositories(UUID organizationId, Set<UUID> packsReachingRequired) {
        // Without a pack that reaches a required one, the count is never used.
        if (packsReachingRequired.isEmpty()) {
            return 0;
        }
        return getActiveRepositoryIds(organizationId).size();
    }

    /**
     * Counts the repositories of each pack: every active repository for a pack that reaches a
     * required pack, otherwise each repository that lists the pack or a pack below it, once.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param reachedPacks          the reached pack ids per pack id
     * @param packsReachingRequired the packs that reach a required pack
     * @param repositoriesByPack    the repository ids per listed pack id
     * @param activeRepositoryCount the number of active repositories
     * @return the number of composing repositories per pack id
     */
    private Map<UUID, Integer> buildRepositoryCounts(Map<UUID, Set<UUID>> reachedPacks, Set<UUID> packsReachingRequired,
                                                     Map<UUID, Set<UUID>> repositoriesByPack, int activeRepositoryCount) {
        Map<UUID, Integer> counts = new HashMap<>();
        // Count the repositories of every pack asked about.
        for (Map.Entry<UUID, Set<UUID>> entry : reachedPacks.entrySet()) {
            // Every active repository composes a pack that reaches a required one; any other
            // pack counts the repositories that list it or a pack below it.
            if (packsReachingRequired.contains(entry.getKey())) {
                counts.put(entry.getKey(), activeRepositoryCount);
            } else {
                // A repository that lists two reached packs composes the pack once.
                Set<UUID> repositories = new HashSet<>();
                for (UUID reached : entry.getValue()) {
                    Set<UUID> listing = repositoriesByPack.get(reached);
                    // A reached pack that no repository lists adds nobody.
                    if (listing != null) {
                        repositories.addAll(listing);
                    }
                }
                counts.put(entry.getKey(), repositories.size());
            }
        }
        return counts;
    }
}
