package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceRiskServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceRiskAssessmentInternal;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskApprovalCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskReviewCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskDetailResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRiskReview;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskReviewOutcome;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskReviewRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;

/**
 * Purpose:
 * Implements {@link ComplianceRiskService}: the writes to an organization's risk
 * register.
 *
 * Bigger picture:
 * A create checks the request and the assets first, then takes the next number from
 * the organization's risk counter, whose upsert holds the key sequence row lock until
 * the transaction ends, and reads the prefix after that lock. Number and key are set
 * before the risk is first flushed; a create that fails rolls its number back. The
 * database generates the score on every write and Hibernate reads it back, so the
 * answer carries the new score and level. The organization ADMIN role is checked
 * once per request by the access interceptor, and a risk or asset of another
 * organization reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class ComplianceRiskServiceImpl implements ComplianceRiskService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceRiskServiceImpl.class);

    // Saves and deletes the organization's risks.
    private final ComplianceRiskRepository riskRepository;

    // Copies the request fields onto a new or existing risk.
    private final ComplianceRiskMapper riskMapper;

    // Checks that the risk exists and that its approval and acceptance are consistent.
    private final ComplianceRiskValidator riskValidator;

    // Resolves the asset, control and vulnerability IDs of a write and applies them to the risk's link sets.
    private final ComplianceRiskMapperHelper riskMapperHelper;

    // Builds the answer of a write in the same shape as a register row.
    private final ComplianceRiskQueryService riskQueryService;

    // Hands out the next risk number under the key sequence row lock.
    private final KeySequenceService keySequenceService;

    // Reads the risk key prefix in force for the organization.
    private final KeySequenceQueryService keySequenceQueryService;

    // Records each write for the audit trail of the logs.
    private final LoggingService loggingService;

    // Stores the reviews of the risks.
    private final ComplianceRiskReviewRepository reviewRepository;

    // UTC clock that stamps the last change of every edit, so the row is always written and its version raised once.
    private final Clock clock;

    /**
     * Creates a risk of the organization on its assets, with the next key of its risk counter.
     *
     * Step 1 - Validate the assessment and the assets:
     * The request is mapped to a new risk, which starts as a DRAFT, since only its owner approves it, and whose owner
     * and acceptance are checked.
     * One {@link ComplianceRiskMapperHelper#replaceAssets} call links the requested
     * assets, and every asset ID must name an asset of the organization. All of this
     * happens before any number is taken, so a refused request never uses up a number.
     *
     * Step 2 - Take the next number and build the key:
     * The number comes from the organization's risk counter, whose upsert holds the
     * key sequence row lock until the transaction ends, so two creates at once never get the
     * same number. The prefix is read after that lock and the key is formatted with
     * Locale.ROOT, so its digits stay ASCII whatever the server's locale.
     *
     * Step 3 - Store the risk:
     * Organization, number, key, creator and last editor are set before the
     * first flush, so the row is never written without them. The database generates
     * the score and Hibernate reads it back.
     *
     * Step 4 - Log the create and return the risk:
     * The create is logged with its key, score and asset count, and the answer has the
     * same shape as a register row, with the level of the new score.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param user           the admin who creates the risk
     * @param organizationId the organization of the request
     * @param request        the risk fields and the IDs of its assets
     * @return the created risk
     */
    @Override
    @Transactional
    public ComplianceRiskDetailResponse createRisk(User user, UUID organizationId,
                                                   ComplianceRiskCreateRequest request) {
        // Record who starts to create a risk in which organization.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_CREATING, user.getId(), organizationId);

        // 1. Validate the assessment and the assets
        // Copy the request onto a new risk, clean its texts and refuse an outside owner or an acceptance without its
        // justification. A new risk waits for its owner's approval.
        ComplianceRisk risk = riskMapper.toEntity(request);
        risk.setApproval(ComplianceRiskApproval.DRAFT);
        normalizeTexts(risk);
        validateAssessment(organizationId, risk);
        // Link the assets of the organization before a number is taken, so a refused request uses none.
        ComplianceLinkReplacementInternal<ComplianceAsset> assets = riskMapperHelper.replaceAssets(organizationId, risk,
                request.assetIds());

        // 2. Take the next number and build the key
        // The counter's upsert holds the key sequence row lock, so two creates at once never get the same number.
        int number = keySequenceService.nextNumber(organizationId, KeySequenceKind.RISK);
        // Read the prefix after that lock, so the key uses the prefix in force at the moment of the number.
        String prefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.RISK);

        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        String key = String.format(Locale.ROOT, ComplianceRiskConstant.KEY_FORMAT, prefix, number);

        // 3. Store the risk
        // Set every column the row needs before the first flush, so it is never written without them.
        risk.setOrganizationId(organizationId);
        risk.setNumber(number);
        risk.setKey(key);
        risk.setCreatedById(user.getId());
        risk.setUpdatedById(user.getId());
        risk = riskRepository.saveAndFlush(risk);

        // 4. Log the create and return the risk
        // Record the key, score and number of assets the risk was stored with.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_CREATED, risk.getId(), organizationId, key,
                risk.getScore(), assets.linked().size());
        // Answer in the same shape as a register row, so the screen needs no second read.
        return riskQueryService.toDetailResponse(organizationId, risk);
    }

    /**
     * Replaces the fields and the asset, control and vulnerability links of a risk of
     * the organization; the key and the number stay.
     *
     * Step 1 - Load the risk and check its version:
     * A risk of another organization or a deleted one answers 404. The version the client
     * read must be the stored one, checked by {@link ComplianceRiskValidator#ensureVersion},
     * so an edit from an older screen is refused with 409 instead of overwriting a newer
     * change of the fields or the links.
     *
     * Step 2 - Copy the fields and check the assessment:
     * {@link ComplianceRiskMapper#updateEntity} copies the client's fields, and the owner
     * and acceptance are checked on the result, so an accepted risk always names its
     * justification. The approval is never copied from a client: only the owner approves.
     * When the risk was APPROVED and the likelihood, impact, treatment, treatment plan, residual
     * level or owner changed, the owner approved something else, so the risk goes back to
     * IN_REVIEW and keeps its approval day and approver as the last approval of record. Other
     * edits (title, description, category, acceptance justification, status, links) keep the approval.
     *
     * Step 3 - Replace the three link sets:
     * One {@link ComplianceRiskMapperHelper} call per list makes each set exactly the
     * requested one: {@link ComplianceRiskMapperHelper#replaceAssets} (at least one asset of
     * the organization), {@link ComplianceRiskMapperHelper#replaceControls} (controls of the
     * organization that treat the risk) and {@link ComplianceRiskMapperHelper#replaceVulnerabilities}
     * (live vulnerabilities of the organization, read through their own query service). A
     * foreign or unknown ID refuses the whole edit, so nothing is half saved.
     *
     * Step 4 - Save, log and return the risk:
     * The caller is recorded as the last editor and the save bumps the version. The
     * database recomputes the score, so the answer carries the new level; the link counts
     * are logged.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-17
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @param request        the new risk fields, the asset, control and vulnerability IDs and the version they are
     *                       based on
     * @return the updated risk
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the risk changed since
     *         the client read it
     */
    @Override
    @Transactional
    public ComplianceRiskDetailResponse updateRisk(User user, UUID organizationId, UUID riskId,
                                                   ComplianceRiskUpdateRequest request) {
        // Record who starts to edit which risk.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_UPDATING, riskId, user.getId(), organizationId);

        // 1. Lock the risk and check its version
        // Lock the risk of this organization, so a second edit based on the same version waits for this one.
        ComplianceRisk risk = riskValidator.ensureRiskExistsForUpdate(organizationId, riskId);
        // Refuse the edit when someone saved the risk after this client read it.
        riskValidator.ensureVersion(organizationId, risk, request.version());

        // 2. Copy the fields and check the assessment
        // Keep what the owner approved, so a change of it can be told from an edit of the description.
        ComplianceRiskAssessmentInternal approvedAssessment = ComplianceRiskAssessmentInternal.of(risk);
        // Copy the new fields, clean the texts and refuse an outside owner or an acceptance without its justification.
        riskMapper.updateEntity(risk, request);
        normalizeTexts(risk);
        validateAssessment(organizationId, risk);
        // An approved risk whose assessment changed goes back to its owner, keeping the day and approver of record.
        resetApprovalOnAssessmentChange(organizationId, risk, approvedAssessment);

        // 3. Replace the three link sets
        // Make the assets, controls and vulnerabilities match the request, each within the organization.
        ComplianceLinkReplacementInternal<ComplianceAsset> assets = riskMapperHelper.replaceAssets(organizationId, risk,
                request.assetIds());
        ComplianceLinkReplacementInternal<ComplianceControl> controls = riskMapperHelper.replaceControls(
                organizationId, risk, request.controlIds());
        ComplianceLinkReplacementInternal<Vulnerability> vulnerabilities = riskMapperHelper.replaceVulnerabilities(
                organizationId, risk, request.vulnerabilityIds());

        // 4. Save, log and return the risk
        // Store the editor and the time of this save; the new time always writes the row, so the version is raised
        // exactly once, also when only the links changed or the same admin saved unchanged fields.
        risk.setUpdatedById(user.getId());
        risk.setUpdatedAt(Instant.now(clock));
        risk = riskRepository.saveAndFlush(risk);
        // Record the score and how many links of each kind the risk keeps.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_UPDATED, riskId, organizationId, risk.getScore(),
                assets.linked().size(), controls.linked().size(), vulnerabilities.linked().size());
        // Answer in the same shape as a register row, with the new version for the next update.
        return riskQueryService.toDetailResponse(organizationId, risk);
    }

    /**
     * Records a review of a risk of the organization and applies it to the risk.
     *
     * Step 1 - Load the risk and check the review:
     * A risk of another organization or a deleted one answers 404. One
     * {@link ComplianceRiskValidator#ensureReviewIsValid} call checks the version, the review day, the next review
     * day and the reviewers, and returns the reviewers. The risk is read under a row lock, so a second review sent
     * with the same version waits for this one and is then refused with 409.
     *
     * Step 2 - Store the review:
     * The review is stored with the organization, the risk, the stripped note, the creator and the reviewer ids.
     *
     * Step 3 - Apply the review to the risk:
     * The risk takes the review day as its last review and the planned day as its next one. The review is CHANGED
     * or NO_CHANGE, as the validator ensures, so the approval stays as it is: only the risk owner approves a risk.
     *
     * Step 4 - Save, log and return the risk:
     * The caller and the time are recorded as the last change, which always writes the risk row, so the version is
     * raised exactly once even when the review leaves every other risk field as it was. The answer carries the new
     * version and the review history.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param user           the admin who records the review
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @param request        the review and the risk version it is based on
     * @return the reviewed risk
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the risk changed since
     *         the client read it
     */
    @Override
    @Transactional
    public ComplianceRiskDetailResponse reviewRisk(User user, UUID organizationId, UUID riskId,
                                                   ComplianceRiskReviewCreateRequest request) {
        // Record who starts to review which risk.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_REVIEWING, riskId, user.getId(), organizationId);

        // 1. Lock the risk and check the review
        // Lock the live risk of this organization, so another organization's risk reads as missing and a second
        // write based on the same version waits for this one.
        ComplianceRisk risk = riskValidator.ensureRiskExistsForUpdate(organizationId, riskId);
        // Refuse a stale version, a review day in the future, a next review out of range or an outside reviewer.
        List<User> reviewers = riskValidator.ensureReviewIsValid(organizationId, risk, request, user);

        // 2. Store the review
        // Copy the review fields and add who wrote it, about which risk, and who took part.
        ComplianceRiskReview review = riskMapper.toReviewEntity(request);
        assignNewReview(review, user, organizationId, risk, reviewers);
        review = reviewRepository.save(review);

        // 3. Apply the review to the risk
        // A reassessment moves the review dates and leaves the approval to the owner.
        risk.setLastReviewedOn(review.getReviewedOn());
        risk.setNextReviewOn(review.getNextReviewOn());

        // 4. Save, log and return the risk
        // Store the editor and the time of this review; the new time always writes the row, so the version is
        // raised exactly once, also when the review leaves every other risk field as it was.
        risk.setUpdatedById(user.getId());
        risk.setUpdatedAt(Instant.now(clock));
        risk = riskRepository.saveAndFlush(risk);
        // Record the review, its outcome and what the risk's approval and next review are now.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_REVIEWED, riskId, organizationId, review.getId(),
                review.getOutcome(), reviewers.size(), risk.getApproval(), risk.getNextReviewOn());
        // Answer with the new version, the review dates and the history, so the screen needs no second read.
        return riskQueryService.toDetailResponse(organizationId, risk);
    }

    /**
     * Records the risk owner's approval of a risk of the organization.
     *
     * Step 1 - Load the risk and check the approval:
     * A risk of another organization or a deleted one answers 404. One
     * {@link ComplianceRiskValidator#ensureApprovalIsValid} call checks the version, that the caller owns the risk,
     * that the owner is no internal auditor and the next review day, and returns today on the business calendar. The
     * risk is read under a row lock, so a second approval or an edit sent with the same version waits and is then
     * refused with 409.
     *
     * Step 2 - Store the approval in the review history:
     * An APPROVED review dated today, written by the owner, with the owner as its only reviewer and the stripped note
     * or a default one, so the history shows every approval with its day and its approver.
     *
     * Step 3 - Approve the risk:
     * The risk is APPROVED today by the owner, and its last and next review days follow the approval. Approving an
     * APPROVED risk again is the periodic re-approval ISO/IEC 27001 8.2 asks for, so it is allowed.
     *
     * Step 4 - Save, log and return the risk:
     * The owner and the time are recorded as the last change, so the version is raised exactly once. The answer
     * carries the new version and the review history.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param user           the member who owns and approves the risk
     * @param organizationId the organization of the request
     * @param riskId         the risk
     * @param request        the next review, the note and the risk version the approval is based on
     * @return the approved risk
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the risk changed since
     *         the client read it
     * @throws com.korur.oba.dojo.exception.internal.auth.ForbiddenException if the caller does not own the risk
     */
    @Override
    @Transactional
    public ComplianceRiskDetailResponse approveRisk(User user, UUID organizationId, UUID riskId,
                                                    ComplianceRiskApprovalCreateRequest request) {
        // Record who starts to approve which risk.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_APPROVING, riskId, user.getId(), organizationId);

        // 1. Lock the risk and check the approval
        // Lock the live risk of this organization, so another organization's risk reads as missing and a second
        // write based on the same version waits for this one.
        ComplianceRisk risk = riskValidator.ensureRiskExistsForUpdate(organizationId, riskId);
        // Refuse a stale version, a caller who is not the owner, an owner who audits, or a next review out of range.
        LocalDate approvedOn = riskValidator.ensureApprovalIsValid(organizationId, risk, request, user);

        // 2. Store the approval in the review history
        ComplianceRiskReview review = reviewRepository.save(buildOwnerApproval(user, organizationId, risk,
                approvedOn, request));

        // 3. Approve the risk
        risk.setApproval(ComplianceRiskApproval.APPROVED);
        risk.setApprovedOn(approvedOn);
        risk.setApprovedById(user.getId());
        risk.setLastReviewedOn(approvedOn);
        risk.setNextReviewOn(request.nextReviewOn());

        // 4. Save, log and return the risk
        // Store the owner and the time of this approval; the new time always writes the row, so the version is
        // raised exactly once.
        risk.setUpdatedById(user.getId());
        risk.setUpdatedAt(Instant.now(clock));
        risk = riskRepository.saveAndFlush(risk);
        // Record the approval, its review and the next review it planned.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_APPROVED, riskId, organizationId, review.getId(),
                approvedOn, risk.getNextReviewOn());
        // Answer with the new version, the approval and the history, so the screen needs no second read.
        return riskQueryService.toDetailResponse(organizationId, risk);
    }

    /**
     * Purpose:
     * Soft deletes a risk of the organization.
     *
     * Bigger picture:
     * Only the risk row is marked deleted. The rows of the three join tables it owns
     * stay but are no longer read, so the register's history stays complete; the
     * number is never reused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param user           the admin who deletes
     * @param organizationId the organization of the request
     * @param riskId         the risk
     */
    @Override
    @Transactional
    public void deleteRisk(User user, UUID organizationId, UUID riskId) {
        // Record who starts to delete which risk.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_DELETING, riskId, user.getId(), organizationId);
        // Load the risk of this organization, so another organization's risk reads as missing.
        ComplianceRisk risk = riskValidator.ensureRiskExists(organizationId, riskId);
        // Marks only the risk as deleted. A JPA delete would also remove the rows of
        // the three join tables the risk owns.
        riskRepository.deleteByIdWithoutRelations(risk.getId());
        // Record that the risk is gone.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_DELETED, riskId, organizationId);
    }

    /**
     * Purpose:
     * Checks the owner, its independence from the internal audit and the acceptance of a risk whose fields the
     * request has just set.
     *
     * Bigger picture:
     * Runs on the mapped entity rather than the request, so a create and an update are
     * checked by the same rules on the values that will be stored.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param organizationId the organization of the request, which the owner must be an active member of
     * @param risk the risk with the request's fields
     */
    private void validateAssessment(UUID organizationId, ComplianceRisk risk) {
        // The owner approves the treatment and accepts the residual risk, so it is an active member.
        riskValidator.ensureOwnerIsMember(organizationId, risk.getOwnerId());
        // An internal auditor stays impartial towards the risks the audit covers, so it owns none.
        riskValidator.ensureOwnerIsNotInternalAuditor(organizationId, risk.getOwnerId());
        // An accepted risk needs its justification.
        riskValidator.validateAcceptance(risk.getTreatment(), risk.getAcceptanceJustification());
    }

    /**
     * Purpose:
     * Normalises the texts the mapper copied onto a risk as sent: strips the required
     * text (title) and stores a blank optional text (category, description, treatmentPlan, acceptanceJustification) as null, stripping the others.
     *
     * Bigger picture:
     * Runs right after the mapper on a create and an update, before any check reads the
     * texts, so the stored values never carry stray whitespace and an optional text has a
     * single empty state that the checks and the clients can rely on.
     * The two rules live in {@link TextUtil#strip} and {@link TextUtil#blankToNull};
     * this method only decides which field gets which.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param risk the ComplianceRisk with the request's fields, changed in place
     */
    private static void normalizeTexts(ComplianceRisk risk) {
        // Required texts are only stripped; optional texts have one empty state, null.
        risk.setTitle(TextUtil.strip(risk.getTitle()));
        risk.setCategory(TextUtil.blankToNull(risk.getCategory()));
        risk.setDescription(TextUtil.blankToNull(risk.getDescription()));
        risk.setTreatmentPlan(TextUtil.blankToNull(risk.getTreatmentPlan()));
        risk.setAcceptanceJustification(TextUtil.blankToNull(risk.getAcceptanceJustification()));
    }

    /**
     * Purpose:
     * Sets the columns of a new review that the request does not carry, and strips its note.
     *
     * Bigger picture:
     * The organization and the risk come from the checked request context and the reviewers from the members the
     * validator resolved, so a body can never file a review under another organization or name an outsider.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param review the new review, changed in place
     * @param user the member who records the review
     * @param organizationId the organization of the request
     * @param risk the reviewed risk
     * @param reviewers the reviewers, active members of the organization
     */
    private static void assignNewReview(ComplianceRiskReview review, User user, UUID organizationId,
                                        ComplianceRisk risk, List<User> reviewers) {
        review.setOrganizationId(organizationId);
        review.setRiskId(risk.getId());
        review.setCreatedById(user.getId());
        review.setNote(TextUtil.strip(review.getNote()));
        // Note every reviewer by id; the names are read from the identity domain when the history is shown.
        for (User reviewer : reviewers) {
            review.getReviewerIds().add(reviewer.getId());
        }
    }

    /**
     * Purpose:
     * Moves an APPROVED risk back to IN_REVIEW when an edit changed what its owner approved.
     *
     * Bigger picture:
     * ISO/IEC 27001 6.1.3 f): the owner approved one rating, treatment, treatment plan and residual level, as the
     * owner of record. A change to any of them, or a new owner, is a new assessment the owner has not approved, so
     * the register must not keep showing it as approved. The day and approver stay as the last approval of record.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param organizationId the organization of the request
     * @param risk the risk with the request's fields, changed in place
     * @param approvedAssessment the assessment the risk had before the edit
     */
    private void resetApprovalOnAssessmentChange(UUID organizationId, ComplianceRisk risk,
                                                 ComplianceRiskAssessmentInternal approvedAssessment) {
        // A risk that is not approved has no approval to lose.
        if (risk.getApproval() != ComplianceRiskApproval.APPROVED) {
            return;
        }
        // An edit that keeps the assessment keeps the approval.
        if (approvedAssessment.equals(ComplianceRiskAssessmentInternal.of(risk))) {
            return;
        }
        risk.setApproval(ComplianceRiskApproval.IN_REVIEW);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, RISK_APPROVAL_RESET, risk.getId(), organizationId,
                risk.getApprovedOn());
    }

    /**
     * Purpose:
     * Builds the review that records the owner's approval in the risk's history.
     *
     * Bigger picture:
     * Every approval stays in the append-only review history with its day, its approver as author and only
     * reviewer, and its note; the note column needs a text, so a blank note becomes the default one.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-17
     * @updated 2026-12-17
     * @param user the owner who approves
     * @param organizationId the organization of the request
     * @param risk the approved risk
     * @param approvedOn the day of the approval, today on the business calendar
     * @param request the approval
     * @return the new review, not yet stored
     */
    private static ComplianceRiskReview buildOwnerApproval(User user, UUID organizationId, ComplianceRisk risk,
                                                           LocalDate approvedOn,
                                                           ComplianceRiskApprovalCreateRequest request) {
        String note = TextUtil.blankToNull(request.note());
        // A blank note is recorded as the default one, since every review carries a note.
        if (note == null) {
            note = ComplianceRiskConstant.APPROVAL_DEFAULT_NOTE;
        }
        ComplianceRiskReview review = ComplianceRiskReview.builder()
                .organizationId(organizationId)
                .riskId(risk.getId())
                .reviewedOn(approvedOn)
                .outcome(ComplianceRiskReviewOutcome.APPROVED)
                .note(note)
                .nextReviewOn(request.nextReviewOn())
                .createdById(user.getId())
                .build();
        review.getReviewerIds().add(user.getId());
        return review;
    }
}
