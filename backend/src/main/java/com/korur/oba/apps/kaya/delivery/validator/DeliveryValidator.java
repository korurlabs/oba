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
import com.korur.oba.apps.kaya.version.dto.request.ProposalFileRequest;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Refuses a proposal from a checkout that cannot go to one pack: a file named twice, files of several
 * packs, or a new file at the repository root with no single root pack. Each refusal is
 * logged before it is thrown.
 */
@Component
@RequiredArgsConstructor
public class DeliveryValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeliveryValidator.class);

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
