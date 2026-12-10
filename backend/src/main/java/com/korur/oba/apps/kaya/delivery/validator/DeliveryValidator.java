package com.korur.oba.apps.kaya.delivery.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.delivery.constant.DeliveryConstant;
import com.korur.oba.apps.kaya.delivery.constant.DeliveryExceptionLogConstant;
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.release.dto.embedded.PackVersionEntry;
import com.korur.oba.apps.kaya.release.entity.Release;
import com.korur.oba.apps.kaya.validation.helper.MountPaths;
import com.korur.oba.apps.kaya.version.dto.request.ProposalFileRequest;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Refuses a proposal from a checkout that cannot go to one pack: a file named twice, files of several
 * packs, a new file at the repository root with no single root pack, or a named pack the proposed
 * paths cannot go to. A member names the pack to override a file a parent pack delivers from a child
 * pack the repository composes, so the change stays in the child and never lands in an unrelated pack.
 * Each refusal is logged before it is thrown.
 */
@Component
@RequiredArgsConstructor
public class DeliveryValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeliveryValidator.class);

    private final PackQueryService packQueryService;
    private final LoggingService loggingService;

    /**
     * Ensures that a proposal names every file once, so that it says one thing about each file.
     *
     * @param machineId the machine that proposes
     * @param files     the proposed files
     * @throws ValidationException {@link ExceptionValidationError#VALIDATION} with the paths named more
     *         than once, sorted
     */
    public void ensureEveryFileIsProposedOnlyOnce(UUID machineId, List<ProposalFileRequest> files) {
        // The paths the proposal names more than once.
        Set<String> filesProposedTwice = selectFilesProposedMoreThanOnce(files);
        // A proposal that names every path once passes.
        if (filesProposedTwice.isEmpty()) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DeliveryExceptionLogConstant.PROPOSAL_FILE_PROPOSED_TWICE,
                machineId, filesProposedTwice.size());
        throw new ValidationException(ExceptionValidationError.VALIDATION,
                Map.of(DeliveryConstant.FIELD_PATHS, List.copyOf(filesProposedTwice)));
    }

    /**
     * Ensures that the pack a proposal names can hold every proposed path. Without a named pack
     * every path goes to the pack that owns it, and there is nothing to check.
     *
     * Steps:
     * 1. Find the named pack among the packs the release composes, at the root or in a mount folder.
     * 2. Find the packs it may override: the pack itself and every parent above it. A pack the release
     *    does not compose overrides nothing, so an unknown pack is refused here as well, not as missing.
     * 3. Refuse every path when the release does not compose the pack.
     * 4. Refuse a delivered path whose delivering pack is not one the named pack may override.
     * 5. Refuse a new path no mounted pack holds when the named pack is mounted, since such a path
     *    belongs at the repository root.
     * 6. Refuse, for a mounted pack, every path outside its namespace.
     * 7. When a path is refused, log the refusal and throw 422 KAY_CFG_040 with the refused paths
     *    by the pack that holds them now.
     *
     * Example: the repository composes child pack oba, whose parent is korur.
     * - oba is named for a rule korur delivered: the check passes, oba overrides the rule.
     * - oba is named for a rule pack kagi delivered: refused, oba is not below kagi.
     * - kagi is named, but the release does not compose it: every path is refused.
     *
     * @param organizationId the organization of the release
     * @param targetPackId   the pack the proposal names; null when it names none
     * @param release        the release the files were edited on
     * @param pathOwners     each proposed path with the pack that holds it now: the delivering pack, the
     *                       mounted pack whose namespace holds a new path, or null for a new path at the
     *                       repository root
     * @throws ValidationException {@link ExceptionDomainKayaError#DELIVERY_PROPOSAL_TARGET_PACK_REFUSED}
     */
    public void ensureTargetPackHoldsPaths(UUID organizationId, UUID targetPackId, Release release,
                                           Map<String, UUID> pathOwners) {
        // Without a named pack every path goes to the pack that owns it.
        if (targetPackId == null) {
            return;
        }
        // Where the release composes the named pack, or null when it does not compose it.
        PackVersionEntry composed = findComposedPack(release, targetPackId);
        // The packs whose files the named pack may override: itself and its parents; none when the
        // release does not compose it, which also keeps an unknown pack from reading as missing.
        Set<UUID> overridable = findOverridablePacks(organizationId, composed);
        // The name that sets the namespace of a mounted pack; null for a pack at the root.
        String mountedName = findMountedName(organizationId, composed);
        // The paths the named pack cannot hold, by the pack that holds them now.
        Map<String, List<String>> refused = selectRefusedPaths(pathOwners, composed, overridable, mountedName);
        if (refused.isEmpty()) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DeliveryExceptionLogConstant.PROPOSAL_TARGET_PACK_REFUSED,
                targetPackId, release.getId(), organizationId, refused.size());
        throw new ValidationException(ExceptionDomainKayaError.DELIVERY_PROPOSAL_TARGET_PACK_REFUSED,
                Map.of(DeliveryConstant.FIELD_TARGET_PACK_ID, targetPackId.toString(),
                        DeliveryConstant.FIELD_OWNERS, refused));
    }

    /**
     * Ensures that one root pack receives the new files at the repository root: the deepest pack the
     * repository composes at its root, its most specific configuration. Two packs at that depth are
     * siblings and neither is more specific, so the proposal is refused with both as candidates rather
     * than given to a pack the member did not name.
     *
     * @param organizationId                  the organization of the repository
     * @param repositoryId                    the repository of the checkout
     * @param aNewFileNeedsTheRootPack        whether a new file at the root has no other pack to go to
     * @param deepestPacksAtTheRepositoryRoot the deepest packs composed at the root; empty when not needed
     * @return the root pack that receives the new files; null when no new file needs one
     * @throws ValidationException {@link ExceptionDomainKayaError#DELIVERY_PROPOSAL_SPANS_OWNERS} with the
     *         candidates
     */
    public UUID ensureOnlyOneRootPackReceivesNewFilesAtTheRepositoryRoot(UUID organizationId, UUID repositoryId,
                                                                        boolean aNewFileNeedsTheRootPack,
                                                                        List<UUID> deepestPacksAtTheRepositoryRoot) {
        // Without a new file at the root no root pack is needed.
        if (!aNewFileNeedsTheRootPack) {
            return null;
        }
        // One deepest root pack receives the new files.
        if (deepestPacksAtTheRepositoryRoot.size() == 1) {
            return deepestPacksAtTheRepositoryRoot.get(0);
        }
        // The packs the member can choose from, as the refusal names them.
        List<String> candidates = buildCandidatePacks(deepestPacksAtTheRepositoryRoot);
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                DeliveryExceptionLogConstant.PROPOSAL_NO_SINGLE_ROOT_PACK_FOR_NEW_FILES,
                repositoryId, organizationId, candidates.size());
        throw new ValidationException(ExceptionDomainKayaError.DELIVERY_PROPOSAL_SPANS_OWNERS,
                Map.of(DeliveryConstant.FIELD_CANDIDATES, candidates));
    }

    /**
     * Ensures that a proposal changes the files of one pack only, and answers which pack that is.
     *
     * @param machineId                the machine that proposes
     * @param releaseId                the release the checkout was edited on
     * @param packThatReceivesEachFile each proposed file with the pack it goes to, in proposal order
     * @return the pack that receives the proposal
     * @throws ValidationException {@link ExceptionDomainKayaError#DELIVERY_PROPOSAL_SPANS_OWNERS} with the
     *         files of each pack
     */
    public UUID ensureProposalChangesOnlyOnePack(UUID machineId, UUID releaseId,
                                                 Map<String, UUID> packThatReceivesEachFile) {
        // The files each pack would receive, in the order the files were proposed.
        Map<String, List<String>> filesEachPackReceives = selectFilesEachPackReceives(packThatReceivesEachFile);
        // A proposal for one pack goes to that pack.
        if (filesEachPackReceives.size() == 1) {
            return packThatReceivesEachFile.values().iterator().next();
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DeliveryExceptionLogConstant.PROPOSAL_CHANGES_SEVERAL_PACKS,
                machineId, releaseId, filesEachPackReceives.size());
        throw new ValidationException(ExceptionDomainKayaError.DELIVERY_PROPOSAL_SPANS_OWNERS,
                Map.of(DeliveryConstant.FIELD_OWNERS, filesEachPackReceives));
    }

    /** The paths named more than once, sorted, so the refusal reads the same on every run. */
    private static Set<String> selectFilesProposedMoreThanOnce(List<ProposalFileRequest> files) {
        Set<String> filesSeen = new HashSet<>();
        Set<String> filesProposedTwice = new TreeSet<>();
        // Note a path the second time it appears.
        for (ProposalFileRequest file : files) {
            if (!filesSeen.add(file.path())) {
                filesProposedTwice.add(file.path());
            }
        }
        return filesProposedTwice;
    }

    /** The release's entry of the pack, ancestors included; null when the release does not compose it. */
    private static PackVersionEntry findComposedPack(Release release, UUID packId) {
        if (release.getPackVersions() == null) {
            return null;
        }
        for (PackVersionEntry entry : release.getPackVersions()) {
            if (entry.packId().equals(packId)) {
                return entry;
            }
        }
        return null;
    }

    private Set<UUID> findOverridablePacks(UUID organizationId, PackVersionEntry composed) {
        Set<UUID> overridable = new HashSet<>();
        if (composed == null) {
            return overridable;
        }
        for (Pack pack : packQueryService.getChain(organizationId, composed.packId())) {
            overridable.add(pack.getId());
        }
        return overridable;
    }

    private String findMountedName(UUID organizationId, PackVersionEntry composed) {
        if (composed == null || composed.rootPath() == null) {
            return null;
        }
        return packQueryService.getEntityById(organizationId, composed.packId()).getName();
    }

    /**
     * The paths the named pack cannot hold, keyed by the id of the pack that holds each now, or by
     * root for a new path that belongs at the repository root. Every path when the release does
     * not compose the named pack.
     */
    private static Map<String, List<String>> selectRefusedPaths(Map<String, UUID> pathOwners, PackVersionEntry composed,
                                                                Set<UUID> overridable, String mountedName) {
        Map<String, List<String>> refused = new LinkedHashMap<>();
        for (Map.Entry<String, UUID> pathOwner : pathOwners.entrySet()) {
            String path = pathOwner.getKey();
            UUID owner = pathOwner.getValue();
            boolean holdable;
            if (composed == null) {
                holdable = false;
            } else if (owner == null) {
                holdable = composed.rootPath() == null;
            } else {
                holdable = overridable.contains(owner);
            }
            if (holdable && mountedName != null) {
                holdable = MountPaths.isInNamespace(path, mountedName, composed.rootPath());
            }
            if (holdable) {
                continue;
            }
            String ownerKey = DeliveryConstant.OWNER_ROOT;
            if (owner != null) {
                ownerKey = owner.toString();
            }
            List<String> paths = refused.get(ownerKey);
            if (paths == null) {
                paths = new ArrayList<>();
                refused.put(ownerKey, paths);
            }
            paths.add(path);
        }
        return refused;
    }

    /** The candidate root packs as the refusal names them. */
    private static List<String> buildCandidatePacks(List<UUID> deepestPacksAtTheRepositoryRoot) {
        List<String> candidates = new ArrayList<>();
        // Name every candidate by its id, in the order the release lists the packs.
        for (UUID candidate : deepestPacksAtTheRepositoryRoot) {
            candidates.add(candidate.toString());
        }
        return candidates;
    }

    /** The files each pack would receive, keyed by pack id, in the order the files were proposed. */
    private static Map<String, List<String>> selectFilesEachPackReceives(Map<String, UUID> packThatReceivesEachFile) {
        Map<String, List<String>> filesEachPackReceives = new LinkedHashMap<>();
        // List every proposed file under the pack it goes to.
        for (Map.Entry<String, UUID> proposedFile : packThatReceivesEachFile.entrySet()) {
            String packKey = proposedFile.getValue().toString();
            List<String> filesOfThePack = filesEachPackReceives.get(packKey);
            // The first file of a pack starts that pack's list.
            if (filesOfThePack == null) {
                filesOfThePack = new ArrayList<>();
                filesEachPackReceives.put(packKey, filesOfThePack);
            }
            filesOfThePack.add(proposedFile.getKey());
        }
        return filesEachPackReceives;
    }
}
