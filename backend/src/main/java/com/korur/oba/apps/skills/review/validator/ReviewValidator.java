package com.korur.oba.apps.skills.review.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.core.exception.enums.ExceptionDomainSkillsError;
import com.korur.oba.apps.skills.review.constant.ReviewConstant;
import com.korur.oba.apps.skills.review.constant.ReviewExceptionLogConstant;
import com.korur.oba.apps.skills.review.dto.request.ReviewRequest;
import com.korur.oba.apps.skills.review.enums.ReviewDecision;
import com.korur.oba.apps.skills.version.entity.Version;
import com.korur.oba.apps.skills.version.enums.VersionStatus;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Refuses the reviewer agent's reads and decisions on a config change that its rules do not allow: a version that no
 * longer waits for a review, a decision on a submit the agent did not read, a change the agent may not decide, and a
 * decision other than an approval or a rejection with its reason. A person's review shares the in-review check. Each
 * refusal is logged before it is thrown.
 */
@Component
@RequiredArgsConstructor
public class ReviewValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ReviewValidator.class);

    private final LoggingService loggingService;

    /**
     * Ensures the version still waits for a review, since only a version in review takes a decision.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param reviewerId the caller
     * @param version    the version
     * @throws ConflictException SKL_CFG_017 naming the version and its status
     */
    public void ensureInReview(UUID reviewerId, Version version) {
        if (version.getStatus() == VersionStatus.IN_REVIEW) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ReviewExceptionLogConstant.NOT_IN_REVIEW,
                version.getId(), version.getStatus(), reviewerId);
        throw new ConflictException(ExceptionDomainSkillsError.REVIEW_VERSION_NOT_IN_REVIEW,
                Map.of(ReviewConstant.FIELD_VERSION_ID, version.getId().toString(),
                        ReviewConstant.FIELD_STATUS, version.getStatus().name()));
    }

    /**
     * Ensures the version in review is still the submit the reviewer agent read. A rejection sends a version back to its
     * proposer as a draft under the same id, and the proposer may change its files and submit it again, so a decision
     * that names only the id could release content the agent never read. The submit time tells the submits apart; it
     * is compared at microseconds, the precision PostgreSQL stores, so a time read back from the database matches the
     * stored one.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param reviewerAgentId the reviewer agent
     * @param version         the version, locked and in review
     * @param submittedAt     when the version was submitted, as the agent's read of the change returned it
     * @throws ConflictException SKL_CFG_017 naming the version and its status, the code a version that left review gets
     */
    public void ensureSubmissionRead(UUID reviewerAgentId, Version version, Instant submittedAt) {
        Instant storedSubmittedAt = version.getSubmittedAt();
        // The same submit as the one the agent read takes the decision.
        if (storedSubmittedAt != null
                && storedSubmittedAt.truncatedTo(ChronoUnit.MICROS).equals(submittedAt.truncatedTo(ChronoUnit.MICROS))) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ReviewExceptionLogConstant.SUBMISSION_NOT_READ,
                reviewerAgentId, submittedAt, version.getId(), storedSubmittedAt);
        throw new ConflictException(ExceptionDomainSkillsError.REVIEW_VERSION_NOT_IN_REVIEW,
                Map.of(ReviewConstant.FIELD_VERSION_ID, version.getId().toString(),
                        ReviewConstant.FIELD_STATUS, version.getStatus().name()));
    }

    /**
     * Ensures the reviewer agent may decide the change: one that runs nothing on a developer's machine and that a
     * person with the ADMIN or OWNER role proposed. Any other change waits for a person.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param reviewerAgentId the reviewer agent
     * @param version         the version
     * @param refusal         why the agent may not decide it, from
     *                        {@link com.korur.oba.apps.skills.review.helper.ReviewAccessHelper#agentRefusal}; empty
     *                        when it may
     * @throws ForbiddenException SKL_CFG_004 naming the version and the reason: EXECUTABLE, AGENT_PROPOSER or
     *                            PROPOSER_ROLE
     */
    public void ensureAgentAllowed(UUID reviewerAgentId, Version version, Optional<String> refusal) {
        if (refusal.isEmpty()) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ReviewExceptionLogConstant.AGENT_REFUSED,
                reviewerAgentId, version.getId(), refusal.get());
        throw new ForbiddenException(ExceptionDomainSkillsError.REVIEW_NOT_ALLOWED,
                Map.of(ReviewConstant.FIELD_VERSION_ID, version.getId().toString(),
                        ReviewConstant.FIELD_REASON, refusal.get()));
    }

    /**
     * Ensures the reviewer agent's decision is an approval or a rejection. The agent decides and does not discuss, so
     * a comment that leaves the change in review is refused.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param reviewerAgentId the reviewer agent
     * @param versionId       the version
     * @param request         the decision as a person's review
     * @throws ValidationException GEN_VAL_001 on the decision for a COMMENT
     */
    public void ensureAgentDecision(UUID reviewerAgentId, UUID versionId, ReviewRequest request) {
        if (request.decision() != ReviewDecision.APPROVE && request.decision() != ReviewDecision.REJECT) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ReviewExceptionLogConstant.AGENT_DECISION_NOT_ALLOWED,
                    reviewerAgentId, request.decision(), versionId);
            throw new ValidationException(ExceptionValidationError.VALIDATION,
                    Map.of(ReviewConstant.FIELD_DECISION, ReviewConstant.AGENT_DECISION_NOT_ALLOWED_MESSAGE));
        }
    }

    /**
     * Ensures a review that does not approve says why. A rejection sends the change back to its proposer and a comment
     * keeps it in review, so both carry a reason the proposer can act on; a person's review and the reviewer agent's
     * decision take the same check.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param reviewerId the person or the reviewer agent who reviews
     * @param versionId  the version
     * @param request    the review, its blank comment already stored as none
     * @throws ValidationException GEN_VAL_001 on the comment for a REJECT or COMMENT without one
     */
    public void ensureCommentGiven(UUID reviewerId, UUID versionId, ReviewRequest request) {
        if (request.decision() != ReviewDecision.APPROVE && request.comment() == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ReviewExceptionLogConstant.COMMENT_MISSING,
                    request.decision(), versionId, reviewerId);
            throw new ValidationException(ExceptionValidationError.VALIDATION,
                    Map.of(ReviewConstant.FIELD_COMMENT, ReviewConstant.COMMENT_REQUIRED_MESSAGE));
        }
    }
}
