package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceRiskServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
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
import com.korur.oba.shrine.identity.mapper.UserFullNameMapper;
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
     * The request is mapped to a new risk, whose approval and acceptance are checked.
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
        // Copy the request onto a new risk, clean its texts and refuse an outside owner or an inconsistent approval or
        // acceptance.
        ComplianceRisk risk = riskMapper.toEntity(request);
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
     * {@link ComplianceRiskMapper#updateEntity} copies the client's fields, and the approval
     * and acceptance are checked on the result, so an approved risk always names its date
     * and approvers and an accepted one its justification.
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
     * @updated 2026-12-09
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
        // Copy the new fields, clean the texts and refuse an outside owner or an inconsistent approval or acceptance.
        riskMapper.updateEntity(risk, request);
        normalizeTexts(risk);
        validateAssessment(organizationId, risk);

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
     * The risk takes the review day as its last review and the planned day as its next one. An APPROVED or
     * RESIDUAL_ACCEPTED review approves the risk on the review day, with the reviewers' full names joined by " and "
     * as approvers, cut to the column; CHANGED and NO_CHANGE keep the approval as it is.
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
        // The approvers text a review that approves the risk records.
        String approvers = buildApprovers(reviewers);
        applyReview(risk, review, approvers);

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
     * Checks the owner, its independence from the internal audit, the approval and the acceptance of a risk whose
     * fields the request has just set.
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
        // An approval needs its date and approver; an accepted risk needs its justification.
        riskValidator.validateApproval(risk.getApproval(), risk.getApprovedOn(), risk.getApprovedBy());
        riskValidator.validateAcceptance(risk.getTreatment(), risk.getAcceptanceJustification());
    }

    /**
     * Purpose:
     * Normalises the texts the mapper copied onto a risk as sent: strips the required
     * text (title) and stores a blank optional text (category, description, treatmentPlan, approvedBy, acceptanceJustification) as null, stripping the others.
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
        risk.setApprovedBy(TextUtil.blankToNull(risk.getApprovedBy()));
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
     * Builds the approvers text of a review that approves a risk: the reviewers' full names joined by " and ", cut
     * to the length of the risk's approvers column.
     *
     * Bigger picture:
     * The approvers of a risk are free text, so an approval set by a review reads like one typed by hand. A user
     * without a name in the profile appears by email, as everywhere else on the platform.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param reviewers the reviewers, never empty
     * @return the approvers text, at most the column length
     */
    private static String buildApprovers(List<User> reviewers) {
        List<String> names = new ArrayList<>();
        // Name every reviewer the way the platform labels a user.
        for (User reviewer : reviewers) {
            names.add(UserFullNameMapper.toUserFullName(reviewer));
        }
        String approvers = String.join(ComplianceRiskConstant.APPROVERS_SEPARATOR, names);
        // A long list is cut to the column, so the review never fails on the length of its names.
        if (approvers.length() > ComplianceRiskConstant.APPROVED_BY_MAX_LENGTH) {
            approvers = approvers.substring(0, ComplianceRiskConstant.APPROVED_BY_MAX_LENGTH).strip();
        }
        return approvers;
    }

    /**
     * Purpose:
     * Applies a stored review to its risk: the review days always, the approval only for an approving outcome.
     *
     * Bigger picture:
     * APPROVED and RESIDUAL_ACCEPTED are the owner approvals ISO/IEC 27001 asks for, so the risk is approved on the
     * review day by the reviewers. CHANGED and NO_CHANGE record a reassessment and keep the approval as it is.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-09
     * @updated 2026-12-09
     * @param risk the reviewed risk, changed in place
     * @param review the stored review
     * @param approvers the approvers text built from the reviewers
     */
    private static void applyReview(ComplianceRisk risk, ComplianceRiskReview review, String approvers) {
        risk.setLastReviewedOn(review.getReviewedOn());
        risk.setNextReviewOn(review.getNextReviewOn());
        // Only an owner approval changes the risk's approval.
        if (review.getOutcome() == ComplianceRiskReviewOutcome.APPROVED
                || review.getOutcome() == ComplianceRiskReviewOutcome.RESIDUAL_ACCEPTED) {
            risk.setApproval(ComplianceRiskApproval.APPROVED);
            risk.setApprovedOn(review.getReviewedOn());
            risk.setApprovedBy(approvers);
        }
    }
}
