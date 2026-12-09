package com.korur.oba.apps.kaya.release.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.pack.service.PackService;
import com.korur.oba.apps.kaya.release.constant.ReleaseConstant;
import com.korur.oba.apps.kaya.release.constant.service.ReleaseServiceLogConstant;
import com.korur.oba.apps.kaya.release.dto.embedded.PackVersionEntry;
import com.korur.oba.apps.kaya.release.dto.internal.CompositionInternal;
import com.korur.oba.apps.kaya.release.dto.internal.PackMountInternal;
import com.korur.oba.apps.kaya.release.dto.request.PackParentRequest;
import com.korur.oba.apps.kaya.release.dto.request.PackRequiredRequest;
import com.korur.oba.apps.kaya.release.dto.request.RepositoryPackItemRequest;
import com.korur.oba.apps.kaya.release.dto.request.RepositoryPackUpdateRequest;
import com.korur.oba.apps.kaya.release.dto.response.PackParentResponse;
import com.korur.oba.apps.kaya.release.dto.response.PackRequiredResponse;
import com.korur.oba.apps.kaya.release.dto.response.RepositoryCreateResponse;
import com.korur.oba.apps.kaya.release.dto.response.RepositoryPackResponse;
import com.korur.oba.apps.kaya.release.entity.Release;
import com.korur.oba.apps.kaya.release.entity.RepositoryPack;
import com.korur.oba.apps.kaya.release.helper.Composer;
import com.korur.oba.apps.kaya.release.mapper.ReleaseMapper;
import com.korur.oba.apps.kaya.release.repository.ReleaseRepository;
import com.korur.oba.apps.kaya.release.repository.RepositoryPackRepository;
import com.korur.oba.apps.kaya.release.service.ReleaseQueryService;
import com.korur.oba.apps.kaya.release.service.ReleaseService;
import com.korur.oba.apps.kaya.release.service.RepositoryPackQueryService;
import com.korur.oba.apps.kaya.release.service.RepositoryPackService;
import com.korur.oba.apps.kaya.release.validator.ReleaseValidator;
import com.korur.oba.apps.kaya.repository.dto.request.RepositoryCreateRequest;
import com.korur.oba.apps.kaya.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.repository.service.RepositoryService;
import com.korur.oba.apps.kaya.validation.dto.embedded.Violation;
import com.korur.oba.apps.kaya.validation.enums.ViolationRule;
import com.korur.oba.apps.kaya.validation.service.ValidationQueryService;
import com.korur.oba.apps.kaya.version.entity.Version;

/**
 * Implements {@link RepositoryPackService}: replaces a repository's pack rows under its release lock
 * and releases the repository when the composed order changed, sets a pack's required flag under
 * the release locks of every active repository, and moves a pack under another parent under the
 * release locks of every repository that composes it or a pack below it, releasing each whose
 * composition changed, and connects a new repository with its chosen packs and its first release
 * under the locks of the required and chosen packs.
 */
@Service
@RequiredArgsConstructor
public class RepositoryPackServiceImpl implements RepositoryPackService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(RepositoryPackServiceImpl.class);
    private static final Pattern ROOT_PATH = Pattern.compile(ReleaseConstant.ROOT_PATH_PATTERN);

    private final RepositoryPackRepository repositoryPackRepository;
    private final ReleaseRepository releaseRepository;
    private final Composer composer;
    private final ReleaseService releaseService;
    private final ReleaseQueryService releaseQueryService;
    private final RepositoryPackQueryService repositoryPackQueryService;
    private final ValidationQueryService validationQueryService;
    private final RepositoryQueryService repositoryQueryService;
    private final RepositoryService repositoryService;
    private final PackQueryService packQueryService;
    private final PackService packService;
    private final ReleaseMapper releaseMapper;
    private final ReleaseValidator releaseValidator;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public RepositoryPackResponse replacePacks(User actor, UUID organizationId, UUID repositoryId,
                                               RepositoryPackUpdateRequest request) {
        List<PackMountInternal> mounts = request.packs().stream()
                .map(item -> new PackMountInternal(item.packId(), item.rootPath()))
                .toList();
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.REPLACING_PACKS,
                actor.getId(), repositoryId, organizationId, mounts);
        repositoryQueryService.getEntityById(organizationId, repositoryId);
        requireValidFolders(organizationId, repositoryId, mounts);
        List<UUID> packIds = mounts.stream().map(PackMountInternal::packId).toList();
        // The packs this change adds or removes are locked first, in id order, with the lock an
        // approval of their versions takes before it reads the repositories that compose them: the
        // approval then sees this repository among the pack's either before or after the change,
        // never half. Packs are read only under these locks, so their current versions are fresh.
        Set<UUID> touched = new TreeSet<>(packIds);
        touched.addAll(currentPackIds(repositoryId));
        touched.forEach(releaseService::lockOwner);
        // Taken before the current composition is read, so two pack changes of one repository apply
        // one after the other and neither releases a composition the other replaced.
        releaseService.lockReleases(repositoryId);

        resolvePacks(organizationId, packIds);
        if (currentMounts(repositoryId).equals(mounts)) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.PACKS_UNCHANGED, repositoryId, organizationId);
            return releaseMapper.toPackResponse(repositoryId, repositoryPackQueryService.getComposedPacks(organizationId, mounts),
                    latestRelease(repositoryId));
        }

        CompositionInternal composition = composer.compose(organizationId, repositoryId, mounts, Map.of());
        validationQueryService.requireValid(validationQueryService.validateComposition(composition.toCandidate()));

        List<RepositoryPack> rows = writeRows(repositoryId, mounts);

        Optional<Release> release = causeOf(composition)
                .flatMap(causeVersionId -> releaseService.releaseRepository(organizationId, repositoryId, causeVersionId));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.PACKS_REPLACED,
                repositoryId, organizationId, rows.size());
        return releaseMapper.toPackResponse(repositoryId, repositoryPackQueryService.getComposedPacks(organizationId, mounts),
                release.orElseGet(() -> latestRelease(repositoryId)));
    }

    @Override
    @Transactional
    public boolean writePacks(UUID organizationId, UUID repositoryId, List<PackMountInternal> mounts) {
        requireValidFolders(organizationId, repositoryId, mounts);
        List<UUID> packIds = mounts.stream().map(PackMountInternal::packId).toList();
        Set<UUID> touched = new TreeSet<>(packIds);
        touched.addAll(currentPackIds(repositoryId));
        touched.forEach(releaseService::lockOwner);
        releaseService.lockReleases(repositoryId);
        resolvePacks(organizationId, packIds);
        if (currentMounts(repositoryId).equals(mounts)) {
            return false;
        }
        List<RepositoryPack> rows = writeRows(repositoryId, mounts);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.PACKS_REPLACED,
                repositoryId, organizationId, rows.size());
        return true;
    }

    @Override
    @Transactional
    public PackRequiredResponse setPackRequired(User actor, UUID organizationId, UUID packId, PackRequiredRequest request) {
        boolean required = request.required();
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.SETTING_PACK_REQUIRED,
                actor.getId(), packId, organizationId, required);
        // The lock an approval of the pack's versions takes, so an approval reads the flag, and the
        // repositories the pack reaches, either before or after this change, never half.
        releaseService.lockOwner(packId);
        Pack pack = packQueryService.getLiveEntityById(organizationId, packId);
        if (required == pack.isRequired()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.PACK_REQUIRED_UNCHANGED,
                    packId, organizationId, required);
            return releaseMapper.toPackRequiredResponse(packId, required, 0);
        }
        // A required pack locks its items for every descendant, so a descendant that overrides one
        // already would be left with an item it may not hold.
        if (required) {
            List<Violation> overrides = releaseQueryService.getLockedOverrides(organizationId, packId);
            if (!overrides.isEmpty()) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.PACK_REQUIRED_OVERRIDDEN,
                        packId, organizationId, overrides.size());
            }
            validationQueryService.requireValid(overrides);
        }
        // Locked in the order every multi-repository release takes them, and before any composition
        // is read, so no release of another owner slips in between the two compositions below.
        List<UUID> repositoryIds = releaseQueryService.getActiveRepositoryIds(organizationId);
        repositoryIds.forEach(releaseService::lockReleases);

        Map<UUID, CompositionInternal> before = new LinkedHashMap<>();
        for (UUID repositoryId : repositoryIds) {
            before.put(repositoryId, composer.compose(organizationId, repositoryId, Map.of()));
        }
        // Written before the compositions after the change are read, which see the flag in this
        // transaction; a refusal below rolls it back with everything else.
        packService.setRequired(organizationId, packId, required);

        List<UUID> changed = new ArrayList<>();
        List<Violation> violations = new ArrayList<>();
        for (UUID repositoryId : repositoryIds) {
            CompositionInternal old = before.get(repositoryId);
            CompositionInternal next = composer.compose(organizationId, repositoryId, Map.of());
            if (next.files().equals(old.files()) && next.conflicts().equals(old.conflicts())) {
                continue;
            }
            violations.addAll(validationQueryService.validateComposition(next.toCandidate()));
            changed.add(repositoryId);
        }
        validationQueryService.requireValid(violations);

        int releaseCount = 0;
        for (UUID repositoryId : changed) {
            if (releaseService.releaseRepository(organizationId, repositoryId, pack.getCurrentVersionId()).isPresent()) {
                releaseCount++;
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.PACK_REQUIRED_RELEASED,
                packId, organizationId, required, releaseCount, repositoryIds.size());
        return releaseMapper.toPackRequiredResponse(packId, required, releaseCount);
    }

    @Override
    @Transactional
    public PackParentResponse setPackParent(User actor, UUID organizationId, UUID packId, PackParentRequest request) {
        UUID parentId = request.parentPackId();
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.SETTING_PACK_PARENT,
                actor.getId(), packId, organizationId, parentId);
        // The locks an approval of the pack, of a pack below it or of the new parent takes, and a
        // delete of the new parent, in id order as a pack list change takes them: an approval then
        // composes the chain and the repositories either before or after the move, never half, and
        // the new parent cannot be deleted under the pack.
        Set<UUID> owners = new TreeSet<>(packQueryService.getDescendantIds(organizationId, packId));
        owners.add(packId);
        if (parentId != null) {
            owners.add(parentId);
        }
        owners.forEach(releaseService::lockOwner);
        Pack pack = packQueryService.getLiveEntityById(organizationId, packId);
        UUID previousParentId = pack.getParentPackId();
        if (Objects.equals(previousParentId, parentId)) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.PACK_PARENT_UNCHANGED,
                    packId, organizationId, parentId);
            return releaseMapper.toPackParentResponse(packId, parentId, 0);
        }
        if (parentId != null) {
            packQueryService.getLiveEntityById(organizationId, parentId);
            // Read under the locks, so a pack that moved below this one meanwhile is seen.
            if (parentId.equals(packId) || packQueryService.getDescendantIds(organizationId, packId).contains(parentId)) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.PACK_PARENT_CYCLE,
                        packId, organizationId, parentId);
                throw new ConflictException(ExceptionDomainKayaError.PACK_PARENT_CYCLE, Map.of(
                        ReleaseConstant.FIELD_PACK_ID, packId.toString(), ReleaseConstant.FIELD_PARENT_PACK_ID, parentId.toString()));
            }
        }
        // The move changes no repository list, only the chains in them, so the same repositories
        // compose the pack before and after. Locked in the order every multi-repository release takes
        // them, and before any composition is read.
        List<UUID> repositoryIds = releaseQueryService.getComposingRepositoryIds(organizationId, packId);
        repositoryIds.forEach(releaseService::lockReleases);
        Map<UUID, CompositionInternal> before = new LinkedHashMap<>();
        for (UUID repositoryId : repositoryIds) {
            before.put(repositoryId, composer.compose(organizationId, repositoryId, Map.of()));
        }
        // Written before the chains and compositions after the move are read, which see it in this
        // transaction; a refusal below rolls it back with everything else.
        packService.setParent(organizationId, packId, parentId);

        List<Violation> violations = new ArrayList<>(releaseQueryService.getChainViolations(organizationId, packId));
        Map<UUID, CompositionInternal> changed = new LinkedHashMap<>();
        for (UUID repositoryId : repositoryIds) {
            CompositionInternal old = before.get(repositoryId);
            CompositionInternal next = composer.compose(organizationId, repositoryId, Map.of());
            if (next.files().equals(old.files()) && next.conflicts().equals(old.conflicts())) {
                continue;
            }
            violations.addAll(validationQueryService.validateComposition(next.toCandidate()));
            changed.put(repositoryId, next);
        }
        validationQueryService.requireValid(violations);

        int releaseCount = 0;
        for (Map.Entry<UUID, CompositionInternal> entry : changed.entrySet()) {
            Optional<Release> release = causeOf(entry.getValue())
                    .flatMap(causeVersionId -> releaseService.releaseRepository(organizationId, entry.getKey(), causeVersionId));
            if (release.isPresent()) {
                releaseCount++;
            }
        }
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.PACK_PARENT_RELEASED,
                packId, organizationId, previousParentId, parentId, releaseCount, repositoryIds.size());
        return releaseMapper.toPackParentResponse(packId, parentId, releaseCount);
    }

    @Override
    @Transactional
    public RepositoryCreateResponse createRepository(User actor, UUID organizationId, RepositoryCreateRequest request) {
        // Record who connects a repository to which organization, so a refused or slow connect can be traced to its request.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.CONNECTING_REPOSITORY_WITH_RELEASE, actor.getId(), organizationId);
        // The packs the owner chose for the repository, in request order, each at the root or in a folder.
        List<PackMountInternal> mounts = selectTheChosenMounts(request);
        // The required packs are the root of every repository and the chosen ones follow, so together they make the first release; id order is the order a pack list change locks them in.
        Set<UUID> composedPacks = collectTheComposedPacks(organizationId, mounts);
        // Hold every composed pack, so an approval of one sees the new repository either before or after, never half, and cannot change the check below.
        lockThePacks(composedPacks);
        // Refuse an unknown, deleted or repeated chosen pack first, so a wrong id never reads as nothing approved.
        resolveTheChosenPacks(organizationId, mounts);
        // Refuse before anything is written when nothing is approved: a delivered checkout without a release would refuse every tool but the read-only ones.
        releaseValidator.ensureAnyPackApproved(actor, organizationId, composedPacks);
        // Add the repository, ACTIVE; a remote the organization already has is refused here.
        RepositoryResponse connectedRepository = repositoryService.createRepository(actor, organizationId, request);
        // Hold the new repository's releases while its first one is written.
        releaseService.lockReleases(connectedRepository.id());
        // Store the chosen packs as the repository's own pack list; a bad folder is refused and rolls the repository back.
        storeTheChosenPacks(organizationId, connectedRepository.id(), mounts);
        // The repository is made of the required packs plus the chosen ones.
        CompositionInternal composition = composer.compose(organizationId, connectedRepository.id(), mounts, Map.of());
        // A composition that breaks a rule is refused, which rolls the new repository back with it.
        validationQueryService.requireValid(validationQueryService.validateComposition(composition.toCandidate()));
        // Write the first release, naming the approved version that caused it.
        Release firstRelease = releaseTheFirstVersion(organizationId, connectedRepository.id(), composition);
        // Record which repository was connected with which release, for the audit trail.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.REPOSITORY_CREATED_RELEASED, connectedRepository.id(), organizationId, firstRelease.getNumber());
        return releaseMapper.toCreateResponse(connectedRepository, firstRelease);
    }

    /** Turns the chosen packs of a connect into mounts in request order; no list means no pack of the repository's own. */
    private List<PackMountInternal> selectTheChosenMounts(RepositoryCreateRequest request) {
        List<PackMountInternal> mounts = new ArrayList<>();
        // A connect without a pack list composes the required packs only.
        if (request.packs() == null) {
            return mounts;
        }
        // Keep the request order, which is the display and composition order of the repository's packs.
        for (RepositoryPackItemRequest item : request.packs()) {
            mounts.add(new PackMountInternal(item.packId(), item.rootPath()));
        }
        return mounts;
    }

    /** Collects the organization's required packs and the chosen ones, in id order. */
    private Set<UUID> collectTheComposedPacks(UUID organizationId, List<PackMountInternal> mounts) {
        Set<UUID> composedPacks = new TreeSet<>(packQueryService.getRequiredPackIds(organizationId));
        // A chosen pack that is also required is composed once, so the set holds it once too.
        for (PackMountInternal mount : mounts) {
            composedPacks.add(mount.packId());
        }
        return composedPacks;
    }

    /** Locks the given packs in id order, the order an approval or a pack list change takes them in. */
    private void lockThePacks(Set<UUID> packs) {
        // Lock every pack, in id order.
        for (UUID pack : packs) {
            releaseService.lockOwner(pack);
        }
    }

    /** Refuses a chosen pack the organization does not have, a deleted one, or one listed twice. */
    private void resolveTheChosenPacks(UUID organizationId, List<PackMountInternal> mounts) {
        // Without chosen packs there is nothing to resolve.
        if (mounts.isEmpty()) {
            return;
        }
        List<UUID> packIds = new ArrayList<>();
        for (PackMountInternal mount : mounts) {
            packIds.add(mount.packId());
        }
        resolvePacks(organizationId, packIds);
    }

    /** Checks the folders of the chosen packs and writes them as the new repository's pack rows. */
    private void storeTheChosenPacks(UUID organizationId, UUID repositoryId, List<PackMountInternal> mounts) {
        // Without chosen packs the repository has no rows of its own, as before packs could be chosen at connect.
        if (mounts.isEmpty()) {
            return;
        }
        requireValidFolders(organizationId, repositoryId, mounts);
        writeRows(repositoryId, mounts);
    }

    /** Writes the new repository's first release, naming the approved version that caused it. */
    private Release releaseTheFirstVersion(UUID organizationId, UUID repositoryId, CompositionInternal composition) {
        UUID causingVersion = causeOf(composition).orElse(null);
        // The check above found an approved version, so a composition without one is a defect; throwing rolls the repository back.
        if (causingVersion == null) {
            throw new InternalServerErrorException(ExceptionInternalError.UNEXPECTED);
        }
        Release firstRelease = releaseService.releaseRepository(organizationId, repositoryId, causingVersion).orElse(null);
        // A release that was not written is a defect too; the repository is not connected without one.
        if (firstRelease == null) {
            throw new InternalServerErrorException(ExceptionInternalError.UNEXPECTED);
        }
        return firstRelease;
    }

    private List<RepositoryPack> writeRows(UUID repositoryId, List<PackMountInternal> mounts) {
        repositoryPackRepository.deleteByRepositoryId(repositoryId);
        List<RepositoryPack> rows = new ArrayList<>();
        for (int position = 0; position < mounts.size(); position++) {
            PackMountInternal mount = mounts.get(position);
            rows.add(RepositoryPack.builder().repositoryId(repositoryId).packId(mount.packId()).rootPath(mount.rootPath())
                    .position(position).build());
        }
        return repositoryPackRepository.saveAll(rows);
    }

    private List<PackMountInternal> currentMounts(UUID repositoryId) {
        return repositoryPackRepository.findByRepositoryIdOrderByPositionAsc(repositoryId).stream()
                .map(row -> new PackMountInternal(row.getPackId(), row.getRootPath()))
                .toList();
    }

    /**
     * Refuses a mount folder that is malformed, starts with a folder of the delivered config, is
     * given to two packs, or lies inside or around another mount's folder: a session in the inner
     * folder would load both packs' AGENTS.md and rules meant for one folder only.
     */
    private void requireValidFolders(UUID organizationId, UUID repositoryId, List<PackMountInternal> mounts) {
        List<String> folders = new ArrayList<>();
        for (PackMountInternal mount : mounts) {
            String root = mount.rootPath();
            if (root == null) {
                continue;
            }
            if (!ROOT_PATH.matcher(root).matches()) {
                throw mountInvalid(organizationId, repositoryId, root, ReleaseConstant.ROOT_PATH_INVALID_MESSAGE);
            }
            String firstSegment = root.split(ReleaseConstant.PATH_SEPARATOR, 2)[0];
            if (ReleaseConstant.RESERVED_ROOTS.contains(firstSegment)) {
                throw mountInvalid(organizationId, repositoryId, root,
                        String.format(ReleaseConstant.ROOT_PATH_RESERVED_MESSAGE, firstSegment));
            }
            for (String other : folders) {
                if (other.equals(root)) {
                    throw mountInvalid(organizationId, repositoryId, root, String.format(ReleaseConstant.ROOT_PATH_TAKEN_MESSAGE, root));
                }
                if (root.startsWith(other + ReleaseConstant.PATH_SEPARATOR) || other.startsWith(root + ReleaseConstant.PATH_SEPARATOR)) {
                    throw mountInvalid(organizationId, repositoryId, root,
                            String.format(ReleaseConstant.ROOT_PATH_OVERLAP_MESSAGE, root, other));
                }
            }
            folders.add(root);
        }
    }

    private ValidationException mountInvalid(UUID organizationId, UUID repositoryId, String root, String reason) {
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.MOUNT_REFUSED, root, repositoryId, organizationId,
                reason);
        return new ValidationException(ExceptionDomainKayaError.PACK_MOUNT_INVALID, Map.of(ReleaseConstant.FIELD_ROOT_PATH, reason));
    }

    private List<UUID> currentPackIds(UUID repositoryId) {
        return repositoryPackRepository.findByRepositoryIdOrderByPositionAsc(repositoryId).stream()
                .map(RepositoryPack::getPackId)
                .toList();
    }

    private Release latestRelease(UUID repositoryId) {
        return releaseRepository.findFirstByRepositoryIdOrderByNumberDesc(repositoryId).orElse(null);
    }

    /**
     * Loads the listed packs in request order. An id the organization does not have answers 404,
     * as everywhere else; a pack listed twice is a violation.
     */
    private List<Pack> resolvePacks(UUID organizationId, List<UUID> packIds) {
        Map<UUID, Pack> found = packQueryService.getEntitiesByIds(organizationId, new HashSet<>(packIds)).stream()
                .collect(Collectors.toMap(Pack::getId, Function.identity()));
        List<Violation> violations = new ArrayList<>();
        Set<UUID> seen = new HashSet<>();
        List<Pack> packs = new ArrayList<>();
        for (UUID packId : packIds) {
            Pack pack = found.get(packId);
            // A deleted pack is kept only as history, so it is composed nowhere and answers like an unknown id.
            if (pack == null || pack.getDeletedAt() != null) {
                loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.PACK_NOT_FOUND, packId, organizationId);
                throw new NotFoundException(ExceptionDomainKayaError.NOT_VERSIONED_RESOURCE_FOUND,
                        Map.of(ReleaseConstant.FIELD_PACK_ID, packId.toString()));
            }
            if (!seen.add(packId)) {
                violations.add(Violation.ofOwner(packId, ViolationRule.PACK_DUPLICATE, ReleaseConstant.PACK_DUPLICATE_MESSAGE));
                continue;
            }
            packs.add(pack);
        }
        validationQueryService.requireValid(violations);
        return packs;
    }

    /**
     * A pack change has no single approved version behind it. The release names the version of the
     * deepest pack at the root, the most specific one the composition rests on, else the first
     * composed version.
     */
    private Optional<UUID> causeOf(CompositionInternal composition) {
        Optional<UUID> deepest = composition.packVersions().reversed().stream()
                .filter(entry -> entry.rootPath() == null && entry.versionId() != null)
                .map(PackVersionEntry::versionId)
                .findFirst();
        return deepest.or(() -> composition.versions().stream().findFirst().map(Version::getId));
    }
}
