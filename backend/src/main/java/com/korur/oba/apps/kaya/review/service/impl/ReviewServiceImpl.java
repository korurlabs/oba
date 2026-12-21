package com.korur.oba.apps.kaya.review.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.apps.kaya.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.kaya.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.kaya.release.entity.Release;
import com.korur.oba.apps.kaya.release.service.ReleaseQueryService;
import com.korur.oba.apps.kaya.release.service.ReleaseService;
import com.korur.oba.apps.kaya.review.constant.ReviewConstant;
import com.korur.oba.apps.kaya.review.constant.service.ReviewServiceLogConstant;
import com.korur.oba.apps.kaya.review.dto.internal.ReviewOutcomeInternal;
import com.korur.oba.apps.kaya.review.dto.request.AgentChangeReviewDecisionRequest;
import com.korur.oba.apps.kaya.review.dto.request.ChangeSubmitRequest;
import com.korur.oba.apps.kaya.review.dto.request.ReviewRequest;
import com.korur.oba.apps.kaya.review.dto.response.AgentChangeReviewDecisionResponse;
import com.korur.oba.apps.kaya.review.dto.response.ReviewResponse;
import com.korur.oba.apps.kaya.review.dto.response.ReviewResultResponse;
import com.korur.oba.apps.kaya.review.entity.Review;
import com.korur.oba.apps.kaya.review.enums.ReviewDecision;
import com.korur.oba.apps.kaya.review.helper.ReviewAccessHelper;
import com.korur.oba.apps.kaya.review.mapper.ReviewMapper;
import com.korur.oba.apps.kaya.review.repository.ReviewRepository;
import com.korur.oba.apps.kaya.review.service.ReviewQueryService;
import com.korur.oba.apps.kaya.review.service.ReviewService;
import com.korur.oba.apps.kaya.review.validator.ReviewValidator;
import com.korur.oba.apps.kaya.validation.dto.embedded.Violation;
import com.korur.oba.apps.kaya.validation.service.ValidationQueryService;
import com.korur.oba.apps.kaya.version.dto.response.VersionResponse;
import com.korur.oba.apps.kaya.version.entity.Version;
import com.korur.oba.apps.kaya.version.enums.VersionStatus;
import com.korur.oba.apps.kaya.version.service.VersionQueryService;
import com.korur.oba.apps.kaya.version.service.VersionService;

/**
 * Implements {@link ReviewService}: checks the reviewer's role and that the proposer never reviews
 * their own version, decides the version through {@link VersionService} and, on approval, releases
 * through {@link ReleaseService} in the same transaction. The reviewer agent's decision goes through the same steps
 * and writes the same rows.
 */
@Service
@RequiredArgsConstructor
public class ReviewServiceImpl implements ReviewService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ReviewServiceImpl.class);

    private final OrganizationAccessQueryService organizationAccessQueryService;
    private final VersionService versionService;
    private final VersionQueryService versionQueryService;
    private final ReleaseService releaseService;
    private final ReleaseQueryService releaseQueryService;
    private final ValidationQueryService validationQueryService;
    private final ReviewRepository reviewRepository;
    private final ReviewAccessHelper reviewAccessHelper;
    private final ReviewMapper reviewMapper;
    private final LoggingService loggingService;
    private final ReviewQueryService reviewQueryService;
    private final ReviewValidator reviewValidator;
    private final AgentReviewValidator agentReviewValidator;

    @Override
    @Transactional
    public VersionResponse submit(User user, UUID organizationId, UUID versionId, ChangeSubmitRequest request) {
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.SUBMITTING,
                user.getId(), versionId, organizationId);
        Version submitted = versionService.submit(user, organizationId, versionId, request.reason());
        // Checked after the version checks, in the same transaction: a refusal rolls the submit back,
        // so the draft stays a draft. A file save does not check the composition rules, because the
        // version domain cannot compose repositories; submit and approval are where they are enforced.
        List<Violation> violations = releaseQueryService.validateVersion(organizationId, submitted);
        if (!violations.isEmpty()) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.SUBMIT_REFUSED,
                    versionId, violations.size());
        }
        validationQueryService.requireValid(violations);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.SUBMITTED,
                versionId, submitted.getPackId(), submitted.getExecutableChange());
        return versionQueryService.getVersionResponse(organizationId, submitted);
    }

    @Override
    @Transactional
    public ReviewResultResponse review(User user, UUID organizationId, UUID versionId, ReviewRequest request) {
        OrganizationMemberRole role = organizationAccessQueryService.verifyTenantAccess(user, organizationId).getRole();
        Version version = versionQueryService.getEntityById(organizationId, versionId);
        requireInReview(user, version);
        if (request.decision() != ReviewDecision.APPROVE && request.comment() == null) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.REVIEW_COMMENT_MISSING,
                    request.decision(), versionId, user.getId());
            throw new ValidationException(ExceptionValidationError.VALIDATION,
                    Map.of(ReviewConstant.FIELD_COMMENT, ReviewConstant.COMMENT_REQUIRED_MESSAGE));
        }
        boolean approve = request.decision() == ReviewDecision.APPROVE;
        requireAllowed(user, role, version, approve);

        ReviewOutcomeInternal outcome = applyDecision(organizationId, version, user.getId(), request);
        // The review with its reviewer's name, as the changes list shows it.
        ReviewResponse reviewResponse = reviewMapper.toResponse(organizationId, outcome.review());
        return reviewMapper.toResultResponse(reviewResponse,
                buildReviewedVersion(organizationId, outcome.version(), reviewResponse),
                releaseQueryService.getReleaseResponses(organizationId, outcome.releases()));
    }

    @Override
    @Transactional
    public AgentChangeReviewDecisionResponse decideAsReviewerAgent(User reviewer, AgentChangeReviewDecisionRequest request) {
        // Record which agent gives which decision on which change.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.AGENT_DECIDING,
                reviewer.getId(), request.decision(), request.versionId());
        // Only the configured reviewer agent decides a change in an admin's place; any other caller is refused before
        // the version is read, so it learns nothing of the change.
        agentReviewValidator.ensureReviewerAgent(reviewer);
        // The reviewer agent acts in its own organization, the one its machine token belongs to.
        UUID organizationId = reviewer.getAgentDetail().getOrganizationId();
        // The version, which another organization's id does not find.
        Version version = versionQueryService.getEntityById(organizationId, request.versionId());
        // Only a version that waits for a review takes a decision.
        reviewValidator.ensureInReview(reviewer.getId(), version);
        // The agent never approves code that runs on a developer's machine, never decides an agent's change and never
        // stands in for the admin a MEMBER's change still needs.
        Optional<String> refusal = reviewQueryService.findAgentRefusal(organizationId, version, reviewer.getId());
        reviewValidator.ensureAgentAllowed(reviewer.getId(), version, refusal);
        // The agent's decision as the review a person leaves, an empty comment stored as none.
        ReviewRequest reviewRequest = reviewMapper.toReviewRequest(request);
        // The agent approves or rejects with a reason; it does not leave comments that keep the change in review.
        reviewValidator.ensureAgentDecision(reviewer.getId(), version.getId(), reviewRequest);
        // Decide the version and record the review by the same steps as a person's review.
        ReviewOutcomeInternal outcome = applyDecision(organizationId, version, reviewer.getId(), reviewRequest);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.AGENT_DECIDED,
                reviewer.getId(), request.decision(), version.getId(), organizationId, outcome.version().getStatus());
        // Show the reviewer agent the decision as stored.
        return reviewMapper.toAgentDecisionResponse(outcome.review(), outcome.version());
    }

    /**
     * Purpose:
     * Decides a version in review and stores the review: an APPROVE approves the version and releases every
     * repository that composes its pack, a REJECT sends it back to its proposer as a draft, and a COMMENT changes
     * nothing but the reviews.
     *
     * Bigger picture:
     * Shared by {@link #review} and {@link #decideAsReviewerAgent}, so a person's review and the reviewer agent's
     * decision write the same rows in the same transaction; who may decide is checked by each caller before.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the organization of the version
     * @param version        the version in review
     * @param reviewerId     the person or the reviewer agent who decides
     * @param request        the decision and the comment
     * @return the version after the decision, the stored review and the releases an approval wrote
     */
    private ReviewOutcomeInternal applyDecision(UUID organizationId, Version version, UUID reviewerId,
                                                ReviewRequest request) {
        UUID versionId = version.getId();
        // The version domain locks the version and its owner and checks the status again under
        // the lock, so two reviewers deciding at once cannot both win.
        Version after = version;
        List<Release> releases = List.of();
        if (request.decision() == ReviewDecision.APPROVE) {
            after = versionService.approve(organizationId, versionId);
            releases = releaseService.releaseVersion(organizationId, after);
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.VERSION_APPROVED,
                    versionId, after.getPackId(), releases.size());
        } else if (request.decision() == ReviewDecision.REJECT) {
            after = versionService.reject(organizationId, versionId);
        }

        Review review = reviewRepository.save(reviewMapper.toEntity(versionId, reviewerId, request));
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.REVIEW_RECORDED,
                reviewerId, request.decision(), versionId, after.getPackId());
        return new ReviewOutcomeInternal(after, review, releases);
    }

    /**
     * Purpose:
     * Builds the version as the review left it. An approval names its reviewer as the approver,
     * because the version records no approver of its own; a reject or a comment leaves it unapproved.
     *
     * Bigger picture:
     * The answer to a review shows the version as the changes list will show it next, approver included;
     * the copy is built by {@link com.korur.oba.apps.kaya.review.mapper.ReviewMapper#toApprovedVersion},
     * the same method the list uses.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param organizationId the organization of the version
     * @param version        the version after the review
     * @param review         the review just recorded, with its reviewer's name
     * @return the version with its proposer's name, its base number and, once approved, its approver
     */
    private VersionResponse buildReviewedVersion(UUID organizationId, Version version, ReviewResponse review) {
        VersionResponse response = versionQueryService.getVersionResponse(organizationId, version);
        // Only an approval names an approver; a comment or a change request leaves it empty.
        if (review.decision() != ReviewDecision.APPROVE) {
            return response;
        }
        return reviewMapper.toApprovedVersion(response, review);
    }

    private void requireInReview(User user, Version version) {
        if (version.getStatus() == VersionStatus.IN_REVIEW) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.REVIEW_NOT_IN_REVIEW,
                version.getId(), version.getStatus(), user.getId());
        throw new ConflictException(ExceptionDomainKayaError.REVIEW_VERSION_NOT_IN_REVIEW,
                Map.of(ReviewConstant.FIELD_VERSION_ID, version.getId().toString(),
                        ReviewConstant.FIELD_STATUS, version.getStatus().name()));
    }

    private void requireAllowed(User user, OrganizationMemberRole role, Version version, boolean approve) {
        Optional<String> refusal = reviewAccessHelper.refusal(user.getId(), role, version, approve);
        if (refusal.isEmpty()) {
            return;
        }
        OrganizationMemberRole required = approve
                ? reviewAccessHelper.requiredRole(version.getExecutableChange())
                : OrganizationMemberRole.ADMIN;
        if (refusal.get().equals(ReviewConstant.REASON_PROPOSER)) {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.REVIEW_BY_PROPOSER,
                    user.getId(), version.getId());
        } else {
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ReviewServiceLogConstant.REVIEW_ROLE_TOO_LOW,
                    user.getId(), role, version.getId(), required);
        }
        throw new ForbiddenException(ExceptionDomainKayaError.REVIEW_NOT_ALLOWED,
                Map.of(ReviewConstant.FIELD_VERSION_ID, version.getId().toString(),
                        ReviewConstant.FIELD_REASON, refusal.get(),
                        ReviewConstant.FIELD_REQUIRED_ROLE, required.name()));
    }
}
