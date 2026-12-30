package com.korur.oba.apps.skills.release.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.release.constant.ReleaseExceptionLogConstant;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Refuses a connect that has nothing to release. A delivered checkout without a release would refuse
 * every tool but the read-only ones, so a repository is connected only when its first release can be
 * written. Each refusal is logged before it is thrown.
 */
@Component
@RequiredArgsConstructor
public class ReleaseValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ReleaseValidator.class);

    private final PackQueryService packQueryService;
    private final LoggingService loggingService;

    /**
     * Ensures that at least one pack of the new repository's first release, or a parent pack above
     * one, has an approved version, because only approved versions go into a release.
     *
     * Steps:
     * 1. For each pack of the first release, walk its chain from the pack up to the top parent pack.
     * 2. Stop at the first pack on any chain with an approved version: the first release can be built.
     * 3. When no pack on any chain has one, log the refusal and throw 409 SKL_CFG_038.
     *
     * The caller has locked the packs before this check, so an approval cannot change the answer
     * while the repository is being connected.
     *
     * Example: the first release holds required pack korur and chosen pack backend-java, whose parent
     * is pack java.
     * - korur has an approved version: the check passes at once.
     * - Only java has an approved version: the check passes, because backend-java's chain includes java.
     * - None of korur, backend-java and java has an approved version: the connect is refused and
     *   nothing is written.
     *
     * @param actor               the user who connects the repository
     * @param organizationId      the organization the repository is connected to
     * @param packsOfFirstRelease the required and chosen packs, already locked by the caller
     * @throws ConflictException {@link ExceptionDomainSkillsError#RELEASE_NOTHING_APPROVED}
     */
    public void ensureAtLeastOnePackOfFirstReleaseIsApproved(User actor, UUID organizationId, Set<UUID> packsOfFirstRelease) {
        // One approved version is enough for a first release.
        if (isAtLeastOnePackOfFirstReleaseApproved(organizationId, packsOfFirstRelease)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ReleaseExceptionLogConstant.REPOSITORY_CREATE_NOTHING_APPROVED,
                actor.getId(), organizationId);
        throw new ConflictException(ExceptionDomainSkillsError.RELEASE_NOTHING_APPROVED);
    }

    /**
     * Tells whether a pack of the first release, or a parent pack above it, has an approved version.
     * Example: backend-java without a version under an approved java answers true.
     */
    private boolean isAtLeastOnePackOfFirstReleaseApproved(UUID organizationId, Set<UUID> packsOfFirstRelease) {
        // Look at the chain of every pack of the first release, from the pack up to its top parent.
        for (UUID packOfFirstRelease : packsOfFirstRelease) {
            // Look at every pack on that chain.
            for (Pack packOnChain : packQueryService.getChain(organizationId, packOfFirstRelease)) {
                // One approved version is enough for a first release, so the search stops there.
                if (packOnChain.getCurrentVersionId() != null) {
                    return true;
                }
            }
        }
        return false;
    }
}
