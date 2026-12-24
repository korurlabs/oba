package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.CompliancePolicyServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.CompliancePolicyConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.CompliancePolicyUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.CompliancePolicyDetailResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.CompliancePolicy;
import com.korur.oba.apps.kazan.compliance.mapper.CompliancePolicyMapper;
import com.korur.oba.apps.kazan.compliance.mapper.CompliancePolicyMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.CompliancePolicyRepository;
import com.korur.oba.apps.kazan.compliance.service.CompliancePolicyQueryService;
import com.korur.oba.apps.kazan.compliance.service.CompliancePolicyService;
import com.korur.oba.apps.kazan.compliance.validator.CompliancePolicyValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.util.TextUtil;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.keysequence.enums.KeySequenceKind;
import com.korur.oba.shrine.keysequence.service.KeySequenceQueryService;
import com.korur.oba.shrine.keysequence.service.KeySequenceService;
import com.korur.oba.shrine.mention.dto.internal.MentionSyncCommand;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.service.MentionService;

/**
 * Purpose:
 * Implements {@link CompliancePolicyService}: the writes to an organization's policy
 * register.
 *
 * Bigger picture:
 * A create checks the request and the controls first, then takes the next number from
 * the organization's policy counter, whose upsert holds the key sequence row lock until
 * the transaction ends, and reads the prefix after that lock. Number and key are set
 * before the policy is first flushed; a create that fails rolls its number back. A
 * policy has no lifecycle: one
 * that exists is in force, and one no longer in force is soft deleted. The
 * organization ADMIN role is checked once per request by the access interceptor, and a
 * policy or control of another organization reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-22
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

    // Checks that the policy exists and that the write is based on its stored version.
    private final CompliancePolicyValidator policyValidator;

    // Resolves the control IDs of a write and applies them to the policy's control links.
    private final CompliancePolicyMapperHelper policyMapperHelper;

    // Builds the answer of a write in the same shape as a policy read.
    private final CompliancePolicyQueryService policyQueryService;

    // Hands out the next policy number under the key sequence row lock.
    private final KeySequenceService keySequenceService;

    // Reads the policy key prefix in force for the organization.
    private final KeySequenceQueryService keySequenceQueryService;

    // Records each write for the audit trail of the logs.
    private final LoggingService loggingService;

    // Keeps the stored mentions of a policy equal to its text.
    private final MentionService mentionService;

    /**
     * Creates a policy of the organization with the next key of its policy counter.
     *
     * Step 1 - Validate the policy and its controls:
     * The request is mapped to a new policy and its texts are cleaned. The owner must be a
     * person who is an active member of the organization. One {@link CompliancePolicyMapperHelper#replaceControls} call
     * links the requested controls, and every control ID must name a control of the
     * organization. All of this happens before any number is taken, so a refused request
     * never uses up a number.
     *
     * Step 2 - Take the next number and build the key:
     * The number comes from the organization's policy counter, whose upsert holds the
     * key sequence row lock until the transaction ends, so two creates at once never get the
     * same number. The prefix is read after that lock and the key is formatted with
     * Locale.ROOT, so its digits stay ASCII whatever the server's locale.
     *
     * Step 3 - Store the policy:
     * Organization, number, key, creator and last editor are set before the first flush,
     * so the row is never written without them.
     *
     * Step 4 - Log the create, sync the mentions and return the policy:
     * The create is logged with its key and control count, never with the
     * text. {@link MentionService#syncMentions} stores whom and what the text mentions in
     * the same transaction, so a failed sync stores no policy. The answer has the shape of
     * a policy read.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-22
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
        // The owner answers for the policy, so it is a person who is an active member of the organization.
        policyValidator.ensureOwnerIsMember(organizationId, policy.getOwnerId());
        // Link the controls of the organization before a number is taken, so a refused request uses none.
        ComplianceLinkReplacementInternal<ComplianceControl> controls = policyMapperHelper.replaceControls(
                organizationId, policy, request.controlIds());

        // 2. Take the next number and build the key
        // The counter's upsert holds the key sequence row lock, so two creates at once never get the same number.
        int number = keySequenceService.nextNumber(organizationId, KeySequenceKind.POLICY);
        // Read the prefix after that lock, so the key uses the prefix in force at the moment of the number.
        String prefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.POLICY);
        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        String key = String.format(Locale.ROOT, CompliancePolicyConstant.KEY_FORMAT, prefix, number);

        // 3. Store the policy
        // Set every column the row needs before the first flush, so it is never written without them.
        policy.setOrganizationId(organizationId);
        policy.setNumber(number);
        policy.setKey(key);
        policy.setCreatedById(user.getId());
        policy.setUpdatedById(user.getId());
        policy = policyRepository.saveAndFlush(policy);

        // 4. Log the create, sync the mentions and return the policy
        // Record the key and number of controls the policy was stored with.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, POLICY_CREATED, policy.getId(), organizationId, key,
                controls.linked().size());
        // Store whom and what the text mentions.
        mentionService.syncMentions(new MentionSyncCommand(organizationId, MentionEntityType.COMPLIANCE_POLICY,
                policy.getId(), user.getId(), policy.getBody(), List.of(), Set.of()));
        // Answer in the shape of a policy read, so the screen needs no second read.
        return policyQueryService.toDetailResponse(organizationId, policy);
    }

    /**
     * Replaces the fields and the control links of a policy of the organization; the key
     * and the number stay.
     *
     * Step 1 - Load the policy and check its version:
     * A policy of another organization or a deleted one answers 404. The version the
     * client read must be the stored one, checked by
     * {@link CompliancePolicyValidator#ensureVersion}, so an edit from an older screen is
     * refused with 409 instead of overwriting a newer change of the text or the links.
     *
     * Step 2 - Copy the fields:
     * {@link CompliancePolicyMapper#updateEntity} copies the client's fields and the texts
     * are cleaned. The owner must be a person who is an active member of the organization.
     *
     * Step 3 - Replace the control set:
     * One {@link CompliancePolicyMapperHelper#replaceControls} call makes the set exactly
     * the requested one; a foreign or unknown ID refuses the whole edit, so nothing is half
     * saved.
     *
     * Step 4 - Save, log, sync the mentions and return the policy:
     * The caller is recorded as the last editor and the save bumps the version. The
     * control count is logged. {@link MentionService#syncMentions} makes the stored
     * mentions equal to the saved text in the same transaction, so a failed sync rolls the
     * edit back.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-22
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

        // 2. Copy the fields
        // Copy the new fields over the stored ones and clean the texts.
        policyMapper.updateEntity(policy, request);
        normalizeTexts(policy);
        // Check the owner on every save, so a policy whose owner left is saved again only with a new owner.
        policyValidator.ensureOwnerIsMember(organizationId, policy.getOwnerId());

        // 3. Replace the control set
        // Make the controls match the request, each within the organization.
        ComplianceLinkReplacementInternal<ComplianceControl> controls = policyMapperHelper.replaceControls(
                organizationId, policy, request.controlIds());

        // 4. Save, log, sync the mentions and return the policy
        // Store the editor of this save.
        policy.setUpdatedById(user.getId());
        policy = policyRepository.saveAndFlush(policy);
        // Record how many controls the policy keeps.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, POLICY_UPDATED, policyId, organizationId,
                controls.linked().size());
        // Make the stored mentions follow the saved text.
        mentionService.syncMentions(new MentionSyncCommand(organizationId, MentionEntityType.COMPLIANCE_POLICY,
                policy.getId(), user.getId(), policy.getBody(), List.of(), Set.of()));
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
     * Strips the title the mapper copied onto a policy as sent.
     *
     * Bigger picture:
     * Runs right after the mapper on a create and an update, so the register never shows
     * or filters by a value with stray whitespace. The text is kept as sent, since leading
     * and trailing whitespace can carry meaning in Markdown.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-08
     * @updated 2026-12-19
     * @param policy the policy with the request's fields, changed in place
     */
    private static void normalizeTexts(CompliancePolicy policy) {
        // The title is required, so it is only stripped, never cleared.
        policy.setTitle(TextUtil.strip(policy.getTitle()));
    }
}
