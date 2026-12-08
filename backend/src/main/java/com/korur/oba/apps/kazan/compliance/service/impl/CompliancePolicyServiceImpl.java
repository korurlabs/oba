package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.CompliancePolicyServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.CompliancePolicyConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyReviewRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyDetailResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.mapper.CompliancePolicyMapper;
import com.korur.oba.apps.kazan.compliance.mapper.CompliancePolicyMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePolicyRepository;
import com.korur.oba.apps.kazan.compliance.service.CompliancePolicyQueryService;
import com.korur.oba.apps.kazan.compliance.service.CompliancePolicyService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.compliance.validator.CompliancePolicyValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements {@link CompliancePolicyService}: the writes to an organization's policy
 * register.
 *
 * Bigger picture:
 * A create checks the request and the controls first, then takes the next number from
 * the organization's policy counter, whose upsert holds the settings row lock until
 * the transaction ends, and reads the prefix after that lock. Number, key and both
 * review dates are set before the policy is first flushed; a create that fails rolls
 * its number back. Today is the UTC day of the injected clock, the same day the
 * review-due filter of the register compares against. A policy has no lifecycle: one
 * that exists is in force, and one no longer in force is soft deleted. The
 * organization ADMIN role is checked once per request by the access interceptor, and a
 * policy or control of another organization reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@Service
@RequiredArgsConstructor
public class CompliancePolicyServiceImpl implements CompliancePolicyService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(CompliancePolicyServiceImpl.class);

    // Saves and soft deletes the organization's policies.
    private final CompliancePolicyRepository policyRepository;

    // Copies the request fields onto a new or existing policy.
    private final CompliancePolicyMapper policyMapper;

    // Checks that the policy exists, that the write is based on its stored version and that the interval is allowed.
    private final CompliancePolicyValidator policyValidator;

    // Resolves the control IDs of a write and applies them to the policy's control links.
    private final CompliancePolicyMapperHelper policyMapperHelper;

    // Builds the answer of a write in the same shape as a policy read.
    private final CompliancePolicyQueryService policyQueryService;

    // Hands out the next policy number under the settings row lock.
    private final ComplianceSettingService settingService;

    // Reads the policy key prefix in force for the organization.
    private final ComplianceSettingQueryService settingQueryService;

    // Gives today in UTC for the review dates.
    private final Clock clock;

    // Records each write for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Creates a policy of the organization with the next key of its policy counter,
     * reviewed today.
     *
     * Step 1 - Validate the policy and its controls:
     * The request is mapped to a new policy, its texts are cleaned and its review
     * interval is checked. One {@link CompliancePolicyMapperHelper#replaceControls} call
     * links the requested controls, and every control ID must name a control of the
     * organization. All of this happens before any number is taken, so a refused request
     * never uses up a number.
     *
     * Step 2 - Take the next number and build the key:
     * The number comes from the organization's policy counter, whose upsert holds the
     * settings row lock until the transaction ends, so two creates at once never get the
     * same number. The prefix is read after that lock and the key is formatted with
     * Locale.ROOT, so its digits stay ASCII whatever the server's locale.
     *
     * Step 3 - Store the policy:
     * Organization, number, key, both review dates, creator and last editor are set
     * before the first flush, so the row is never written without them. The policy counts
     * as reviewed today, so its next review falls one interval later.
     *
     * Step 4 - Log the create and return the policy:
     * The create is logged with its key, next review and control count, never with the
     * text, and the answer has the shape of a policy read.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who creates the policy
     * @param organizationId the organization of the request
     * @param request        the policy fields and the IDs of its controls
     * @return the created policy
     */
    @Override
    @Transactional
    public CompliancePolicyDetailResponse createPolicy(User user, UUID organizationId,
                                                       CompliancePolicyCreateRequest request) {
        // Record who starts to create a policy in which organization.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, POLICY_CREATING, user.getId(), organizationId);

        // 1. Validate the policy and its controls
        // Copy the request onto a new policy and clean its texts.
        CompliancePolicy policy = policyMapper.toEntity(request);
        normalizeTexts(policy);
        // The next review is derived from the interval, so an interval outside the allowed months is refused.
        policyValidator.ensureReviewIntervalInRange(policy.getReviewIntervalMonths());
        // Link the controls of the organization before a number is taken, so a refused request uses none.
        ComplianceLinkReplacementInternal<ComplianceControl> controls = policyMapperHelper.replaceControls(
                organizationId, policy, request.controlIds());

        // 2. Take the next number and build the key
        // The counter's upsert holds the settings row lock, so two creates at once never get the same number.
        int number = settingService.nextPolicyNumber(organizationId);
        // Read the prefix after that lock, so the key uses the prefix in force at the moment of the number.
        String prefix = settingQueryService.getPolicyKeyPrefix(organizationId);
        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        String key = String.format(Locale.ROOT, CompliancePolicyConstant.KEY_FORMAT, prefix, number);

        // 3. Store the policy
        // A new policy is in force from today, which counts as its first review.
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        recordReview(policy, today);
        // Set every column the row needs before the first flush, so it is never written without them.
        policy.setOrganizationId(organizationId);
        policy.setNumber(number);
        policy.setKey(key);
        policy.setCreatedById(user.getId());
        policy.setUpdatedById(user.getId());
        policy = policyRepository.saveAndFlush(policy);

        // 4. Log the create and return the policy
        // Record the key, next review and number of controls the policy was stored with.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, POLICY_CREATED, policy.getId(), organizationId, key,
                policy.getNextReviewOn(), controls.linked().size());
        // Answer in the shape of a policy read, so the screen needs no second read.
        return policyQueryService.toDetailResponse(organizationId, policy);
    }

    /**
     * Replaces the fields and the control links of a policy of the organization; the key,
     * the number and the last review stay.
     *
     * Step 1 - Load the policy and check its version:
     * A policy of another organization or a deleted one answers 404. The version the
     * client read must be the stored one, checked by
     * {@link CompliancePolicyValidator#ensureVersion}, so an edit from an older screen is
     * refused with 409 instead of overwriting a newer change of the text or the links.
     *
     * Step 2 - Copy the fields and move the next review:
     * {@link CompliancePolicyMapper#updateEntity} copies the client's fields, the texts are
     * cleaned and the interval is checked. An edit is not a review, so the last review
     * stays and the next review is the last review plus the interval; when the interval is
     * unchanged that is the date already stored.
     *
     * Step 3 - Replace the control set:
     * One {@link CompliancePolicyMapperHelper#replaceControls} call makes the set exactly
     * the requested one; a foreign or unknown ID refuses the whole edit, so nothing is half
     * saved.
     *
     * Step 4 - Save, log and return the policy:
     * The caller is recorded as the last editor and the save bumps the version. The
     * interval, next review and control count are logged.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param policyId       the policy
     * @param request        the new policy fields, the control IDs and the version they are based on
     * @return the updated policy
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the policy changed since
     *         the client read it
     */
    @Override
    @Transactional
    public CompliancePolicyDetailResponse updatePolicy(User user, UUID organizationId, UUID policyId,
                                                       CompliancePolicyUpdateRequest request) {
        // Record who starts to edit which policy.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, POLICY_UPDATING, policyId, user.getId(), organizationId);

        // 1. Load the policy and check its version
        // Load the policy of this organization, so another organization's policy reads as missing.
        CompliancePolicy policy = policyValidator.ensurePolicyExists(organizationId, policyId);
        // Refuse the edit when someone saved the policy after this client read it.
        policyValidator.ensureVersion(organizationId, policy, request.version());

        // 2. Copy the fields and move the next review
        // Copy the new fields over the stored ones and clean the texts.
        policyMapper.updateEntity(policy, request);
        normalizeTexts(policy);
        // The next review is derived from the interval, so an interval outside the allowed months is refused.
        policyValidator.ensureReviewIntervalInRange(policy.getReviewIntervalMonths());
        // An edit is no review: the last review stays, and a new interval moves the next review at once.
        recordReview(policy, policy.getLastReviewedOn());

        // 3. Replace the control set
        // Make the controls match the request, each within the organization.
        ComplianceLinkReplacementInternal<ComplianceControl> controls = policyMapperHelper.replaceControls(
                organizationId, policy, request.controlIds());

        // 4. Save, log and return the policy
        // Store the editor of this save.
        policy.setUpdatedById(user.getId());
        policy = policyRepository.saveAndFlush(policy);
        // Record the interval, the next review and how many controls the policy keeps.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, POLICY_UPDATED, policyId, organizationId,
                policy.getReviewIntervalMonths(), policy.getNextReviewOn(), controls.linked().size());
        // Answer in the shape of a policy read, with the new version for the next write.
        return policyQueryService.toDetailResponse(organizationId, policy);
    }

    /**
     * Purpose:
     * Marks a policy of the organization reviewed today.
     *
     * Bigger picture:
     * The review is the planned check of ISO/IEC 27001: the last review becomes today in
     * UTC and the next review one interval later, which takes the policy off the
     * review-due list. Text and controls stay. The version the reviewer read must be the
     * stored one, so a review never confirms a text changed after the reviewer read it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who records the review
     * @param organizationId the organization of the request
     * @param policyId       the policy
     * @param request        the version the review is based on
     * @return the reviewed policy
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the policy changed since
     *         the reviewer read it
     */
    @Override
    @Transactional
    public CompliancePolicyDetailResponse reviewPolicy(User user, UUID organizationId, UUID policyId,
                                                       CompliancePolicyReviewRequest request) {
        // Record who starts to review which policy.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, POLICY_REVIEWING, policyId, user.getId(), organizationId);
        // Load the policy of this organization, so another organization's policy reads as missing.
        CompliancePolicy policy = policyValidator.ensurePolicyExists(organizationId, policyId);
        // Refuse the review when the policy changed after the reviewer read it.
        policyValidator.ensureVersion(organizationId, policy, request.version());
        // The review happens today, so the next one falls one interval later.
        LocalDate today = LocalDate.now(clock.withZone(ZoneOffset.UTC));
        recordReview(policy, today);
        // Store the reviewer as the last editor.
        policy.setUpdatedById(user.getId());
        policy = policyRepository.saveAndFlush(policy);
        // Record the new review dates.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, POLICY_REVIEWED, policyId, organizationId,
                policy.getLastReviewedOn(), policy.getNextReviewOn());
        // Answer in the shape of a policy read, with the new version for the next write.
        return policyQueryService.toDetailResponse(organizationId, policy);
    }

    /**
     * Purpose:
     * Soft deletes a policy of the organization.
     *
     * Bigger picture:
     * A policy no longer in force is deleted, not retired. Only the policy row is marked
     * deleted. The rows of the join table it owns stay but are no longer read, so the
     * register's history stays complete; the number is never reused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param user           the admin who deletes
     * @param organizationId the organization of the request
     * @param policyId       the policy
     */
    @Override
    @Transactional
    public void deletePolicy(User user, UUID organizationId, UUID policyId) {
        // Record who starts to delete which policy.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, POLICY_DELETING, policyId, user.getId(), organizationId);
        // Load the policy of this organization, so another organization's policy reads as missing.
        CompliancePolicy policy = policyValidator.ensurePolicyExists(organizationId, policyId);
        // Marks only the policy as deleted. A JPA delete would also remove the rows of the
        // join table the policy owns.
        policyRepository.deleteByIdWithoutRelations(policy.getId());
        // Record that the policy is gone.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, POLICY_DELETED, policyId, organizationId);
    }

    /**
     * Purpose:
     * Sets the last review of a policy to the given day and its next review to that day
     * plus the policy's interval.
     *
     * Bigger picture:
     * The one rule for both review dates: a create and a review pass today, an edit passes
     * the stored last review so only a new interval moves the next review. The next review
     * always lies after the last one, which the column check of the table also demands.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param policy     the policy whose interval is already set, changed in place
     * @param reviewedOn the day of the last review
     */
    private static void recordReview(CompliancePolicy policy, LocalDate reviewedOn) {
        // The next review falls one interval after the last one.
        policy.setLastReviewedOn(reviewedOn);
        policy.setNextReviewOn(reviewedOn.plusMonths(policy.getReviewIntervalMonths()));
    }

    /**
     * Purpose:
     * Strips the title and the owner role the mapper copied onto a policy as sent.
     *
     * Bigger picture:
     * Runs right after the mapper on a create and an update, so the register never shows
     * or filters by a value with stray whitespace. The text is kept as sent, since leading
     * and trailing whitespace can carry meaning in Markdown.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-08
     * @param policy the policy with the request's fields, changed in place
     */
    private static void normalizeTexts(CompliancePolicy policy) {
        // Both are required, so they are only stripped, never cleared.
        policy.setTitle(TextUtil.strip(policy.getTitle()));
        policy.setOwnerRole(TextUtil.strip(policy.getOwnerRole()));
    }
}
