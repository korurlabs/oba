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
 * packs, a new file at the repository root with no single root pack, or a receiving pack that may not
 * take the files. A member names a receiving pack so that a child pack overrides a file its parent pack
 * delivers, and the change stays in the child and never lands in an unrelated pack. Each refusal is
 * logged before it is thrown.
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
     * Ensures that the receiving pack is delivered to the repository by the release the checkout was
     * edited on, at the root or in a mounted folder. Without a receiving pack every file goes to the pack
     * that delivered it, and there is nothing to check. A pack the organization does not have is not
     * delivered either, so it is refused the same way and not as missing.
     *
     * Example: the release delivers korur and its child oba; kagi is named but not delivered, so every
     * file is refused.
     *
     * @param organizationId            the organization of the release
     * @param receivingPackId           the pack the proposal names; null when it names none
     * @param release                   the release the checkout was edited on
     * @param packThatDeliveredEachFile each proposed file with the pack that delivered it, the mounted
     *                                  pack whose folder holds a new file, or null for a new file at the
     *                                  repository root
     * @return where the release delivers the receiving pack; null when the proposal names none
     * @throws ValidationException {@link ExceptionDomainKayaError#DELIVERY_PROPOSAL_TARGET_PACK_REFUSED}
     *         with every file, by the pack that delivered it
     */
    public PackVersionEntry ensureReceivingPackIsDeliveredToThisRepository(UUID organizationId, UUID receivingPackId,
                                                                          Release release,
                                                                          Map<String, UUID> packThatDeliveredEachFile) {
        // Without a receiving pack every file goes to the pack that delivered it.
        if (receivingPackId == null) {
            return null;
        }
        // Where the release delivers the receiving pack, or nothing when it does not deliver it.
        PackVersionEntry receivingPackInTheRelease = findReceivingPackInTheRelease(release, receivingPackId);
        // A delivered receiving pack passes.
        if (receivingPackInTheRelease != null) {
            return receivingPackInTheRelease;
        }
        // Every proposed file is refused, listed under the pack that delivered it.
        Map<String, List<String>> refusedFilesByPack = buildRefusedFilesByThePackThatDeliveredThem(
                new ArrayList<>(packThatDeliveredEachFile.keySet()), packThatDeliveredEachFile);
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, DeliveryExceptionLogConstant.PROPOSAL_RECEIVING_PACK_NOT_DELIVERED,
                receivingPackId, release.getId(), organizationId);
        throw new ValidationException(ExceptionDomainKayaError.DELIVERY_PROPOSAL_TARGET_PACK_REFUSED,
                Map.of(DeliveryConstant.FIELD_TARGET_PACK_ID, receivingPackId.toString(),
                        DeliveryConstant.FIELD_OWNERS, refusedFilesByPack));
    }

    /**
     * Ensures that the receiving pack inherits every file it would override: each file a pack delivers,
     * or a mounted pack's folder holds, comes from the receiving pack itself or one of its parent packs.
     * A new file at the repository root is left to the folder check.
     *
     * Example: the release delivers korur and its child oba side by side with kagi.
     * - oba receives a rule korur delivered: it passes, oba overrides the rule.
     * - oba receives a rule kagi delivered: refused, oba does not inherit from kagi.
     *
     * @param organizationId            the organization of the release
     * @param receivingPackInTheRelease where the release delivers the receiving pack; null when the
     *                                  proposal names none
     * @param release                   the release the checkout was edited on
     * @param packThatDeliveredEachFile each proposed file with the pack that delivered it, or null for a
     *                                  new file at the repository root
     * @throws ValidationException {@link ExceptionDomainKayaError#DELIVERY_PROPOSAL_TARGET_PACK_REFUSED}
     *         with the files it does not inherit, by the pack that delivered them
     */
    public void ensureReceivingPackInheritsEveryFileItWouldOverride(UUID organizationId,
                                                                    PackVersionEntry receivingPackInTheRelease,
                                                                    Release release,
                                                                    Map<String, UUID> packThatDeliveredEachFile) {
        // Without a receiving pack every file goes to the pack that delivered it.
        if (receivingPackInTheRelease == null) {
            return;
        }
        // The packs whose files the receiving pack inherits: the pack itself and every parent pack above it.
        Set<UUID> receivingPackAndItsParentPacks = findReceivingPackAndItsParentPacks(organizationId,
                receivingPackInTheRelease);
        // The files another pack delivered that the receiving pack does not inherit.
        List<String> filesItDoesNotInherit = selectFilesTheReceivingPackDoesNotInherit(packThatDeliveredEachFile,
                receivingPackAndItsParentPacks);
        // A pack that inherits every file passes.
        if (filesItDoesNotInherit.isEmpty()) {
            return;
        }
        // The refused files, listed under the pack that delivered them.
        Map<String, List<String>> refusedFilesByPack = buildRefusedFilesByThePackThatDeliveredThem(
                filesItDoesNotInherit, packThatDeliveredEachFile);
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                DeliveryExceptionLogConstant.PROPOSAL_RECEIVING_PACK_DOES_NOT_INHERIT_FILES,
                receivingPackInTheRelease.packId(), release.getId(), organizationId, refusedFilesByPack.size());
        throw new ValidationException(ExceptionDomainKayaError.DELIVERY_PROPOSAL_TARGET_PACK_REFUSED,
                Map.of(DeliveryConstant.FIELD_TARGET_PACK_ID, receivingPackInTheRelease.packId().toString(),
                        DeliveryConstant.FIELD_OWNERS, refusedFilesByPack));
    }

    /**
     * Ensures that a mounted receiving pack takes only files inside its own folder, the part of the
     * folder its name marks. A new file at the repository root belongs to a pack at the root, so a mounted
     * receiving pack cannot take it. A receiving pack at the root takes files anywhere.
     *
     * Example: oba is mounted at projects/oba. A new rule .agents/rules/new.md lies at the repository
     * root, outside oba's folder, so it is refused under root.
     *
     * @param organizationId            the organization of the release
     * @param receivingPackInTheRelease where the release delivers the receiving pack; null when the
     *                                  proposal names none
     * @param release                   the release the checkout was edited on
     * @param packThatDeliveredEachFile each proposed file with the pack that delivered it, or null for a
     *                                  new file at the repository root
     * @throws ValidationException {@link ExceptionDomainKayaError#DELIVERY_PROPOSAL_TARGET_PACK_REFUSED}
     *         with the files outside the folder, by the pack that delivered them or root
     */
    public void ensureNewFilesLieInsideTheReceivingPacksFolder(UUID organizationId,
                                                               PackVersionEntry receivingPackInTheRelease,
                                                               Release release,
                                                               Map<String, UUID> packThatDeliveredEachFile) {
        // Without a receiving pack every file goes to the pack that delivered it.
        if (receivingPackInTheRelease == null) {
            return;
        }
        // A receiving pack at the repository root has no folder, so every file may go to it.
        if (receivingPackInTheRelease.rootPath() == null) {
            return;
        }
        // The name that marks the receiving pack's files inside its folder.
        String folderNameOfTheReceivingPack = packQueryService.getEntityById(organizationId,
                receivingPackInTheRelease.packId()).getName();
        // The files outside that part of the folder, new files at the repository root included.
        List<String> filesOutsideTheFolder = selectFilesOutsideTheReceivingPacksFolder(packThatDeliveredEachFile,
                folderNameOfTheReceivingPack, receivingPackInTheRelease.rootPath());
        // A proposal whose files all lie inside the folder passes.
        if (filesOutsideTheFolder.isEmpty()) {
            return;
        }
        // The refused files, listed under the pack that delivered them, or root.
        Map<String, List<String>> refusedFilesByPack = buildRefusedFilesByThePackThatDeliveredThem(
                filesOutsideTheFolder, packThatDeliveredEachFile);
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR,
                DeliveryExceptionLogConstant.PROPOSAL_FILES_OUTSIDE_RECEIVING_PACK_FOLDER,
                receivingPackInTheRelease.packId(), release.getId(), organizationId, refusedFilesByPack.size());
        throw new ValidationException(ExceptionDomainKayaError.DELIVERY_PROPOSAL_TARGET_PACK_REFUSED,
                Map.of(DeliveryConstant.FIELD_TARGET_PACK_ID, receivingPackInTheRelease.packId().toString(),
                        DeliveryConstant.FIELD_OWNERS, refusedFilesByPack));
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

    /** The release's record of the receiving pack, parent packs included; null when it does not deliver it. */
    private static PackVersionEntry findReceivingPackInTheRelease(Release release, UUID receivingPackId) {
        // A release from before packs were recorded delivers no pack.
        if (release.getPackVersions() == null) {
            return null;
        }
        // Look for the receiving pack among the packs the release delivers.
        for (PackVersionEntry deliveredPack : release.getPackVersions()) {
            if (deliveredPack.packId().equals(receivingPackId)) {
                return deliveredPack;
            }
        }
        return null;
    }

    /** The receiving pack and every parent pack above it, whose files it inherits. */
    private Set<UUID> findReceivingPackAndItsParentPacks(UUID organizationId, PackVersionEntry receivingPackInTheRelease) {
        Set<UUID> receivingPackAndItsParentPacks = new HashSet<>();
        // Note every pack of the chain from the receiving pack up to its topmost parent pack.
        for (Pack pack : packQueryService.getChain(organizationId, receivingPackInTheRelease.packId())) {
            receivingPackAndItsParentPacks.add(pack.getId());
        }
        return receivingPackAndItsParentPacks;
    }

    /** The files another pack delivered or holds that the receiving pack does not inherit, in proposal order. */
    private static List<String> selectFilesTheReceivingPackDoesNotInherit(Map<String, UUID> packThatDeliveredEachFile,
                                                                          Set<UUID> receivingPackAndItsParentPacks) {
        List<String> filesItDoesNotInherit = new ArrayList<>();
        // Look at every proposed file; a new file at the repository root is left to the folder check.
        for (Map.Entry<String, UUID> proposedFile : packThatDeliveredEachFile.entrySet()) {
            UUID packThatDeliveredTheFile = proposedFile.getValue();
            if (packThatDeliveredTheFile != null && !receivingPackAndItsParentPacks.contains(packThatDeliveredTheFile)) {
                filesItDoesNotInherit.add(proposedFile.getKey());
            }
        }
        return filesItDoesNotInherit;
    }

    /** The files outside the part of a mounted receiving pack's folder its name marks, in proposal order. */
    private static List<String> selectFilesOutsideTheReceivingPacksFolder(Map<String, UUID> packThatDeliveredEachFile,
                                                                          String folderNameOfTheReceivingPack,
                                                                          String folderOfTheReceivingPack) {
        List<String> filesOutsideTheFolder = new ArrayList<>();
        // Look at every proposed file.
        for (Map.Entry<String, UUID> proposedFile : packThatDeliveredEachFile.entrySet()) {
            String path = proposedFile.getKey();
            boolean isNewFileAtTheRepositoryRoot = proposedFile.getValue() == null;
            // A new file at the repository root, or a file outside the pack's part of its folder, is refused.
            if (isNewFileAtTheRepositoryRoot
                    || !MountPaths.isInNamespace(path, folderNameOfTheReceivingPack, folderOfTheReceivingPack)) {
                filesOutsideTheFolder.add(path);
            }
        }
        return filesOutsideTheFolder;
    }

    /**
     * The refused files, keyed by the id of the pack that delivered each, or by root for a new file at
     * the repository root, in proposal order.
     */
    private static Map<String, List<String>> buildRefusedFilesByThePackThatDeliveredThem(List<String> refusedFiles,
                                                                                        Map<String, UUID> packThatDeliveredEachFile) {
        Map<String, List<String>> refusedFilesByPack = new LinkedHashMap<>();
        // List every refused file under its pack.
        for (String refusedFile : refusedFiles) {
            UUID packThatDeliveredTheFile = packThatDeliveredEachFile.get(refusedFile);
            String packKey = DeliveryConstant.OWNER_ROOT;
            // A file a pack delivered is listed under that pack; a new file at the root under root.
            if (packThatDeliveredTheFile != null) {
                packKey = packThatDeliveredTheFile.toString();
            }
            List<String> filesOfThePack = refusedFilesByPack.get(packKey);
            // The first refused file of a pack starts that pack's list.
            if (filesOfThePack == null) {
                filesOfThePack = new ArrayList<>();
                refusedFilesByPack.put(packKey, filesOfThePack);
            }
            filesOfThePack.add(refusedFile);
        }
        return refusedFilesByPack;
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
