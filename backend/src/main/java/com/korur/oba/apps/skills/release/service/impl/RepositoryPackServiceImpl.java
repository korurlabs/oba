package com.korur.oba.apps.skills.release.service.impl;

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
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.pack.service.PackService;
import com.korur.oba.apps.skills.release.constant.ReleaseConstant;
import com.korur.oba.apps.skills.release.constant.service.ReleaseServiceLogConstant;
import com.korur.oba.apps.skills.release.dto.embedded.PackVersionEntry;
import com.korur.oba.apps.skills.release.dto.internal.CompositionInternal;
import com.korur.oba.apps.skills.release.dto.internal.PackMountInternal;
import com.korur.oba.apps.skills.release.dto.request.PackParentRequest;
import com.korur.oba.apps.skills.release.dto.request.PackRequiredRequest;
import com.korur.oba.apps.skills.release.dto.request.RepositoryPackItemRequest;
import com.korur.oba.apps.skills.release.dto.request.RepositoryPackUpdateRequest;
import com.korur.oba.apps.skills.release.dto.response.PackParentResponse;
import com.korur.oba.apps.skills.release.dto.response.PackRequiredResponse;
import com.korur.oba.apps.skills.release.dto.response.RepositoryCreateResponse;
import com.korur.oba.apps.skills.release.dto.response.RepositoryPackResponse;
import com.korur.oba.apps.skills.release.entity.Release;
import com.korur.oba.apps.skills.release.entity.RepositoryPack;
import com.korur.oba.apps.skills.release.helper.Composer;
import com.korur.oba.apps.skills.release.mapper.ReleaseMapper;
import com.korur.oba.apps.skills.release.repository.ReleaseRepository;
import com.korur.oba.apps.skills.release.repository.RepositoryPackRepository;
import com.korur.oba.apps.skills.release.service.ReleaseQueryService;
import com.korur.oba.apps.skills.release.service.ReleaseService;
import com.korur.oba.apps.skills.release.service.RepositoryPackQueryService;
import com.korur.oba.apps.skills.release.service.RepositoryPackService;
import com.korur.oba.apps.skills.release.validator.ReleaseValidator;
import com.korur.oba.apps.skills.repository.dto.request.RepositoryCreateRequest;
import com.korur.oba.apps.skills.repository.dto.response.RepositoryResponse;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.repository.service.RepositoryService;
import com.korur.oba.apps.skills.validation.dto.embedded.Violation;
import com.korur.oba.apps.skills.validation.enums.ViolationRule;
import com.korur.oba.apps.skills.validation.service.ValidationQueryService;
import com.korur.oba.apps.skills.version.entity.Version;

/**
 * Implements {@link RepositoryPackService}: replaces a repository's pack rows under its release lock
 * and releases the repository when the composed order changed, sets a pack's required flag under
 * the release locks of every active repository, and moves a pack under another parent under the
 * release locks of every repository that composes it or a pack below it, releasing each whose
 * composition changed, and connects a new repository with its chosen packs and its first release
 * while holding the locks of the required and chosen packs, see {@link #createRepository}.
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
                throw new ConflictException(ExceptionDomainSkillsError.PACK_PARENT_CYCLE, Map.of(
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

    /**
     * Connects a new repository with the packs the owner chose, and writes its first release, in one
     * transaction: a refusal at any step leaves no repository, no pack row and no release behind.
     *
     * Steps:
     * 1. Read the packs chosen in the request, in request order, each with its folder or none.
     * 2. Find the packs of the first release: the organization's required packs plus the chosen ones.
     * 3. Lock those packs, in id order. Approving a pack version takes the same lock before it reads
     *    which repositories use the pack. Without it, an approval running at the same time would not
     *    see the new repository and would skip it, while this connect builds the first release from
     *    the pack's previous version: the new repository would keep a stale pack list.
     * 4. Refuse a chosen pack the organization does not have, has deleted, or that is listed twice.
     * 5. Refuse when no pack of the first release, nor a parent pack above one, has an approved version.
     * 6. Create the repository and lock its releases.
     * 7. Check the folders of the chosen packs and save them as the repository's pack rows.
     * 8. Compose the packs, check the composition against the rules, then build and sign the first release.
     *
     * Example: the organization requires pack korur, and the owner chooses pack backend-java in folder
     * services/api.
     * - Step 3 locks korur and backend-java, in id order.
     * - Step 7 saves one row: backend-java in services/api at position 0. The required pack korur gets
     *   no row, because every repository of the organization gets it anyway.
     * - Step 8 writes release 1: korur at the repository root first, then backend-java in services/api.
     * - When neither korur nor backend-java, nor a parent pack of either, has an approved version,
     *   step 5 refuses with 409 SKL_CFG_038 and no repository is created.
     */
    @Override
    @Transactional
    public RepositoryCreateResponse createRepository(User actor, UUID organizationId, RepositoryCreateRequest request) {
        // Record who connects a repository to which organization, so a refused or slow connect can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.CONNECTING_REPOSITORY_WITH_RELEASE, actor.getId(), organizationId);
        // Step 1: the packs the owner chose, such as backend-java in folder services/api.
        List<PackMountInternal> packsChosenByOwner = readPacksChosenInConnectRequest(request);
        // Step 2: the required packs plus the chosen ones, such as korur and backend-java.
        Set<UUID> packsOfFirstRelease = findRequiredAndChosenPacksForFirstRelease(organizationId, packsChosenByOwner);
        // Step 3: an approval of one of these packs now waits until this connect has finished.
        lockPacksSoNoPackApprovalRunsWhileConnecting(packsOfFirstRelease);
        // Step 4: a wrong pack id is reported as not found, not as nothing approved.
        ensureEveryChosenPackExistsInOrganization(organizationId, packsChosenByOwner);
        // Step 5: without an approved version there is nothing to release, so nothing is written.
        releaseValidator.ensureAtLeastOnePackOfFirstReleaseIsApproved(actor, organizationId, packsOfFirstRelease);
        // Step 6: create the repository as ACTIVE; a remote the organization already has is refused.
        RepositoryResponse connectedRepository = repositoryService.createRepository(actor, organizationId, request);
        // Step 6: no other release of this repository is written while the first one is.
        releaseService.lockReleases(connectedRepository.id());
        // Step 7: a bad folder is refused here and rolls the repository back.
        saveChosenPacksAsRepositoryPackRows(organizationId, connectedRepository.id(), packsChosenByOwner);
        // Step 8: compose the required packs at the root, then the chosen packs.
        CompositionInternal composition = composer.compose(organizationId, connectedRepository.id(), packsChosenByOwner, Map.of());
        // Step 8: a composition that breaks a rule is refused and rolls the repository back.
        validationQueryService.requireValid(validationQueryService.validateComposition(composition.toCandidate()));
        // Step 8: build and sign release 1.
        Release firstRelease = releaseTheFirstVersion(organizationId, connectedRepository.id(), composition);
        // Record which repository was connected with which release, for the audit trail.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReleaseServiceLogConstant.REPOSITORY_CREATED_RELEASED, connectedRepository.id(), organizationId, firstRelease.getNumber());
        return releaseMapper.toCreateResponse(connectedRepository, firstRelease);
    }

    /**
     * Reads the packs chosen in the connect request, in request order. Example: packs
     * [backend-java in services/api] gives one entry; a request without packs gives an empty list.
     */
    private List<PackMountInternal> readPacksChosenInConnectRequest(RepositoryCreateRequest request) {
        List<PackMountInternal> packsChosenByOwner = new ArrayList<>();
        // A connect without a pack list gets the required packs only.
        if (request.packs() == null) {
            return packsChosenByOwner;
        }
        // Keep the request order: it is the order the repository's packs are shown and composed in.
        for (RepositoryPackItemRequest chosenPack : request.packs()) {
            packsChosenByOwner.add(new PackMountInternal(chosenPack.packId(), chosenPack.rootPath()));
        }
        return packsChosenByOwner;
    }

    /**
     * Finds the packs of the first release, sorted by id. Example: required pack korur and chosen pack
     * backend-java give {korur, backend-java}; choosing korur as well still gives it once.
     */
    private Set<UUID> findRequiredAndChosenPacksForFirstRelease(UUID organizationId, List<PackMountInternal> packsChosenByOwner) {
        Set<UUID> packsOfFirstRelease = new TreeSet<>(packQueryService.getRequiredPackIds(organizationId));
        // A chosen pack that is also required is in the release once.
        for (PackMountInternal chosenPack : packsChosenByOwner) {
            packsOfFirstRelease.add(chosenPack.packId());
        }
        return packsOfFirstRelease;
    }

    /**
     * Takes the lock an approval of each pack takes, in id order, until the transaction ends. Example:
     * while korur is locked here, approving a new korur version waits for this connect to finish.
     */
    private void lockPacksSoNoPackApprovalRunsWhileConnecting(Set<UUID> packsOfFirstRelease) {
        // Id order is the order every other pack change locks in, so two changes never wait on each other in a circle.
        for (UUID packOfFirstRelease : packsOfFirstRelease) {
            releaseService.lockOwner(packOfFirstRelease);
        }
    }

    /**
     * Refuses a chosen pack the organization does not have, has deleted, or that is listed twice.
     * Example: a pack id of another organization answers 404 SKL_NF_001 with that packId.
     */
    private void ensureEveryChosenPackExistsInOrganization(UUID organizationId, List<PackMountInternal> packsChosenByOwner) {
        // Without chosen packs there is nothing to check.
        if (packsChosenByOwner.isEmpty()) {
            return;
        }
        List<UUID> chosenPackIds = new ArrayList<>();
        for (PackMountInternal chosenPack : packsChosenByOwner) {
            chosenPackIds.add(chosenPack.packId());
        }
        resolvePacks(organizationId, chosenPackIds);
    }

    /**
     * Checks the folders of the chosen packs and saves them as the repository's pack rows, by position.
     * Example: backend-java in services/api becomes the row at position 0; no chosen packs saves no row.
     */
    private void saveChosenPacksAsRepositoryPackRows(UUID organizationId, UUID repositoryId, List<PackMountInternal> packsChosenByOwner) {
        // Without chosen packs the repository has no rows of its own and gets the required packs only.
        if (packsChosenByOwner.isEmpty()) {
            return;
        }
        requireValidFolders(organizationId, repositoryId, packsChosenByOwner);
        writeRows(repositoryId, packsChosenByOwner);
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
        return new ValidationException(ExceptionDomainSkillsError.PACK_MOUNT_INVALID, Map.of(ReleaseConstant.FIELD_ROOT_PATH, reason));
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
                throw new NotFoundException(ExceptionDomainSkillsError.NOT_VERSIONED_RESOURCE_FOUND,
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
