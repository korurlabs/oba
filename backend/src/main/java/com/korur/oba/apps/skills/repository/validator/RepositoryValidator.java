package com.korur.oba.apps.skills.repository.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.repository.constant.RepositoryConstant;
import com.korur.oba.apps.skills.repository.constant.RepositoryExceptionLogConstant;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.enums.RepositoryStatus;
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Refuses the remotes and repositories a connect or an ingest may not use: a remote Skills cannot read,
 * a remote the organization already has, and an archived repository. A raw remote may carry an access
 * token, so no refusal logs or echoes it. Each refusal is logged before it is thrown.
 */
@Component
@RequiredArgsConstructor
public class RepositoryValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(RepositoryValidator.class);

    private final LoggingService loggingService;

    /**
     * Ensures the remote has a normal form, that is, Skills can read it as a git remote.
     *
     * @param organizationId      the organization of the request
     * @param normalizedRemoteUrl the remote in its normal form, null when it has none
     * @throws BadRequestException GEN_API_001 with the reason, never the remote
     */
    public void ensureRemoteAccepted(UUID organizationId, String normalizedRemoteUrl) {
        if (normalizedRemoteUrl != null) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, RepositoryExceptionLogConstant.REMOTE_URL_INVALID, organizationId);
        throw new BadRequestException(ExceptionApiError.BAD_REQUEST,
                Map.of(RepositoryConstant.FIELD_REMOTE_URL, RepositoryConstant.REMOTE_URL_INVALID_MESSAGE));
    }

    /**
     * Ensures the connect added the repository, so the organization did not have its remote already,
     * active or archived. The insert skips an existing remote rather than failing on the unique key,
     * so of two simultaneous connects the second is refused here.
     *
     * @param actor             the user who connects the repository
     * @param organizationId    the organization the repository is connected to
     * @param repositoriesAdded the rows the insert added, 0 when the remote was there already
     * @param repository        the repository stored under the remote
     * @throws ConflictException {@link ExceptionDomainSkillsError#VAL_REPOSITORY_EXISTS} naming the repository and its status
     */
    public void ensureRemoteNotAlreadyConnected(User actor, UUID organizationId, int repositoriesAdded, Repository repository) {
        if (repositoriesAdded != 0) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, RepositoryExceptionLogConstant.REPOSITORY_EXISTS,
                actor.getId(), organizationId, repository.getId(), repository.getStatus());
        throw new ConflictException(ExceptionDomainSkillsError.VAL_REPOSITORY_EXISTS,
                Map.of(RepositoryConstant.FIELD_REPOSITORY_ID, repository.getId().toString(),
                        RepositoryConstant.FIELD_STATUS, repository.getStatus().name()));
    }

    /**
     * Ensures the repository is not archived: an archived repository takes no new sessions, so its
     * ingest is refused.
     *
     * @param organizationId the organization of the ingest
     * @param repository     the repository ingest records into
     * @throws ValidationException {@link ExceptionDomainSkillsError#VAL_REPOSITORY_ARCHIVED} naming the repository
     */
    public void ensureRepositoryNotArchived(UUID organizationId, Repository repository) {
        if (repository.getStatus() != RepositoryStatus.ARCHIVED) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, RepositoryExceptionLogConstant.REPOSITORY_ARCHIVED,
                repository.getId(), organizationId);
        throw new ValidationException(ExceptionDomainSkillsError.VAL_REPOSITORY_ARCHIVED,
                Map.of(RepositoryConstant.FIELD_REPOSITORY_ID, repository.getId().toString()));
    }
}
