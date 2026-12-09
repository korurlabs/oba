package com.korur.oba.apps.kaya.release.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.release.constant.ReleaseExceptionLogConstant;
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
     * Ensures a pack the new repository composes, or one of its ancestors, has an approved version.
     * The composed packs are the organization's required packs plus the repository's chosen ones,
     * and the composer puts each pack's approved chain into the release, so this is exactly when a
     * new repository's composition has a version to release.
     *
     * @param actor          the user who connects the repository
     * @param organizationId the organization the repository is connected to
     * @param composedPacks  the required and chosen packs, already locked by the caller
     * @throws ConflictException {@link ExceptionDomainKayaError#RELEASE_NOTHING_APPROVED}
     */
    public void ensureAnyPackApproved(User actor, UUID organizationId, Set<UUID> composedPacks) {
        // One approved version is enough for a first release.
        if (isAnyPackApproved(organizationId, composedPacks)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ReleaseExceptionLogConstant.REPOSITORY_CREATE_NOTHING_APPROVED,
                actor.getId(), organizationId);
        throw new ConflictException(ExceptionDomainKayaError.RELEASE_NOTHING_APPROVED);
    }

    /** Tells whether a composed pack, or any pack above it on its chain, has an approved version. */
    private boolean isAnyPackApproved(UUID organizationId, Set<UUID> composedPacks) {
        // Look at the chain of every composed pack, from the pack up to its root.
        for (UUID composedPack : composedPacks) {
            // Look at every pack on that chain.
            for (Pack pack : packQueryService.getChain(organizationId, composedPack)) {
                // One approved version is enough for a first release, so the search stops there.
                if (pack.getCurrentVersionId() != null) {
                    return true;
                }
            }
        }
        return false;
    }
}
