package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceControlServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlOutcomeUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlStatusUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlDetailResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreSnapshotEventType;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceScoreService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.keysequence.enums.KeySequenceKind;
import com.korur.oba.apps.kazan.keysequence.service.KeySequenceQueryService;
import com.korur.oba.apps.kazan.keysequence.service.KeySequenceService;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements {@link ComplianceControlService}: writes an organization's controls and
 * keeps its compliance score in step with them.
 *
 * Bigger picture:
 * Every write first takes the organization's scoring lock through
 * {@link ComplianceScoreService#lockScore}, and only then loads the control. A write
 * that loaded the control before a concurrent scoring change committed would
 * otherwise put the old weight, category or outcome back without a recalculation.
 * Holding the lock first makes each write see the committed control, which keeps the
 * stored score equal to the formula over the committed controls. Only creates,
 * deletes and changes of weight, category or outcome recalculate and may write a
 * snapshot; text and status changes do not.
 *
 * The lock orders writes, but it cannot tell whether the admin saw the control as it
 * is now. Every change of an existing control therefore names the version the client
 * read, and {@link ComplianceControlValidator#ensureVersion} refuses another one with
 * 409 and the stored version, so an admin never overwrites a change made after they
 * loaded the control. Hibernate bumps the version on every write of the row.
 *
 * A create takes the next number from the organization's counter after the name
 * check, and the counter's upsert holds the key sequence row lock until the transaction
 * ends. The prefix is read only after that lock, so a prefix change that committed
 * first is used, and a create that fails rolls its number back. The key is fixed at
 * creation, so a later prefix change leaves it as it is, and the counter never goes
 * down, so a delete never frees a number.
 *
 * The organization ADMIN role is checked once per request by the access
 * interceptor ({@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor}),
 * and a control of another organization reads as missing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-07
 */
@Service
@RequiredArgsConstructor
public class ComplianceControlServiceImpl implements ComplianceControlService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceControlServiceImpl.class);

    // Saves and deletes the controls.
    private final ComplianceControlRepository controlRepository;

    // Copies the client's fields onto a new or changed control.
    private final ComplianceControlMapper controlMapper;

    // Loads the organization's control and checks its name and the client's version.
    private final ComplianceControlValidator controlValidator;

    // Resolves the requirement and asset IDs of an update and replaces the control's link sets with them.
    private final ComplianceControlMapperHelper controlMapperHelper;

    // Builds the detail every write answers with, so a write and a read return the same shape.
    private final ComplianceControlQueryService controlQueryService;

    // Takes the organization's scoring lock and recalculates the score after a scoring change.
    private final ComplianceScoreService complianceScoreService;

    // Hands out the next control number from the organization's counter.
    private final KeySequenceService keySequenceService;

    // Reads the key prefix in force for a new control.
    private final KeySequenceQueryService keySequenceQueryService;

    // Records each write for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Creates a control with the next number and the key prefix in force.
     *
     * Step 1 - Lock the score and check the name:
     * The scoring lock of {@link ComplianceScoreService#lockScore} orders this create
     * after any concurrent control write, and the name must be free in the
     * organization, checked by {@link ComplianceControlValidator#ensureNameIsUnique}.
     *
     * Step 2 - Take the number and build the key:
     * The organization's counter hands out the next number through
     * {@link KeySequenceService#nextNumber}; the prefix is read after that
     * through {@link KeySequenceQueryService#getPrefix}, so a prefix
     * change that committed first is used. Prefix and number make the key, such as KCTL-23.
     *
     * Step 3 - Default outcome and status:
     * A missing outcome starts as {@link ComplianceControlOutcome#TODO}, and a missing
     * status follows from the outcome through {@link ComplianceControlStatus#fromOutcome}.
     *
     * Step 4 - Save, recalculate and answer:
     * The control is saved at version 0 through {@link #saveControl}, which turns a lost
     * name race into the name conflict, and the score is recalculated through
     * {@link ComplianceScoreService#recalculate}, since a new control changes the weight
     * the score is computed over.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param user           the admin who creates, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param request        the fields of the new control
     * @return the created control, as a {@link ComplianceControlDetailResponse} with version 0 and no
     *         requirement IDs
     * @throws ConflictException if the organization already has a control with the name
     */
    @Override
    @Transactional
    public ComplianceControlDetailResponse createControl(User user, UUID organizationId,
                                                         ComplianceControlCreateRequest request) {
        // Record who creates which control where, so a surprising new control can be traced to its request.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_CREATING, user.getId(), organizationId, request.name());
        // Take the organization's scoring lock, so this create waits for any control write in progress.
        complianceScoreService.lockScore(organizationId);
        // A control name is used once per organization, so a taken name is refused before a number is spent.
        controlValidator.ensureNameIsUnique(organizationId, request.name());
        // Take the next number from the organization's counter; a create that fails later rolls it back.
        int number = keySequenceService.nextNumber(organizationId, KeySequenceKind.CONTROL);
        // Read the prefix after the counter lock, so a prefix change that committed first is used.
        String prefix = keySequenceQueryService.getPrefix(organizationId, KeySequenceKind.CONTROL);
        // Prefix and number make the key, such as KCTL-23; Locale.ROOT keeps the digits ASCII on any server.
        String key = String.format(Locale.ROOT, ComplianceControlConstant.KEY_FORMAT, prefix, number);
        // A new control is not assessed yet, unless the admin already names its outcome.
        ComplianceControlOutcome startingOutcome = chooseStartingOutcome(request.outcome());
        // The status follows that outcome, unless the admin names one.
        ComplianceControlStatus startingStatus = chooseStartingStatus(request.status(), startingOutcome);
        // Put the admin's fields together with the number, key, outcome and status worked out above.
        ComplianceControl newControl = buildNewControl(request, organizationId, number, key, startingOutcome,
                startingStatus);
        // Save at once, so a lost name race is answered as a taken name.
        ComplianceControl savedControl = saveControl(newControl, organizationId);
        // A new control changes the weight the score is computed over, so the score is recalculated.
        complianceScoreService.recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_CREATED, user.getId());
        // Answer with the same detail a read of the control returns.
        ComplianceControlDetailResponse createdControl = controlQueryService.toDetailResponse(savedControl);
        // Record the new control with the values that feed the score.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_CREATED, savedControl.getId(), organizationId, key,
                savedControl.getWeight(), savedControl.getCategory(), startingOutcome, startingStatus);
        return createdControl;
    }

    /**
     * Replaces the fields and the requirement and asset links of a control against the version the client read.
     *
     * Step 1 - Lock the score, load the control, check version and name, resolve the requirements:
     * The scoring lock orders this edit after any concurrent control write. The
     * version the client read must be the stored one, checked by
     * {@link ComplianceControlValidator#ensureVersion}, otherwise someone changed the
     * control since and the edit is refused with 409. The new name must not belong to
     * another control of the organization. The requirement IDs are resolved by
     * {@link ComplianceControlMapperHelper#resolveRequirements}, which collapses
     * duplicates and refuses IDs that name no requirement, before anything changes.
     *
     * Step 2 - Work out outcome and status:
     * A missing outcome keeps the current one, so an edit of the texts alone cannot
     * reset a recorded outcome; the status follows {@link #chooseStatusAfterTheEdit}.
     *
     * Step 3 - Save:
     * The fields are copied onto the control by {@link ComplianceControlMapper#updateEntity},
     * the requirement links are set to the full requested set by one
     * {@link ComplianceControlMapperHelper#replaceRequirements} call, over every
     * framework, and one {@link ComplianceControlMapperHelper#replaceAssets} call makes
     * the protected assets exactly the requested set; every asset ID must name an asset
     * of the organization, or the whole edit is refused naming the foreign IDs. The
     * control is saved at once through {@link #saveControl}, which bumps the version.
     * Requirement and asset links do not take part in the score.
     *
     * Step 4 - Recalculate when needed and answer:
     * Only a change of weight, category or outcome recalculates the score; {@link #pickTheTrendEvent}
     * picks the snapshot event, or none when the score inputs stayed the same.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param user           the admin who edits, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @param request        the new fields, the full sets of requirement and asset IDs and the version they are
     *                       based on
     * @return the updated control, as a {@link ComplianceControlDetailResponse} with its new version and
     *         link IDs
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no control with the ID
     * @throws ConflictException if the control changed since the client read it, or another control
     *         has the name
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if a requirement ID
     *         names no requirement, or an asset ID no asset of the organization
     */
    @Override
    @Transactional
    public ComplianceControlDetailResponse updateControl(User user, UUID organizationId, UUID controlId,
                                                         ComplianceControlUpdateRequest request) {
        // Record who edits which control and which version they read, so a refused edit can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_UPDATING, user.getId(), controlId, organizationId,
                request.version());
        // Take the organization's scoring lock, so this edit waits for any control write in progress.
        complianceScoreService.lockScore(organizationId);
        // Load the control; a control of another organization reads as missing.
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);
        // The admin must have edited the control as it is now; a change made since they loaded it is refused.
        controlValidator.ensureVersion(organizationId, control, request.version());
        // The new name must not belong to another control of the organization.
        controlValidator.ensureNameIsUnique(organizationId, request.name(), controlId);
        // Resolve the requirements before anything changes, so an unknown requirement leaves the control untouched.
        List<ComplianceRequirement> requirementsTheControlServes = controlMapperHelper.resolveRequirements(control,
                request.requirementIds());
        // An edit of the texts alone sends no outcome, so the recorded one is kept and the score does not drop.
        ComplianceControlOutcome outcomeAfterTheEdit = chooseOutcomeAfterTheEdit(request.outcome(), control.getOutcome());
        // A new outcome means the control was re-assessed, which moves its status and the score.
        boolean outcomeChanged = outcomeAfterTheEdit != control.getOutcome();
        // Weight and category feed the score too, so their change also recalculates it.
        boolean weightOrCategoryChanged = isWeightOrCategoryChanged(request, control);
        // The status the admin names wins; otherwise a re-assessed control moves with its outcome.
        ComplianceControlStatus statusAfterTheEdit = chooseStatusAfterTheEdit(request.status(), outcomeAfterTheEdit,
                outcomeChanged, control.getStatus());
        // Copy the admin's fields onto the control.
        controlMapper.updateEntity(control, request);
        // Store the outcome worked out above.
        control.setOutcome(outcomeAfterTheEdit);
        // Store the status worked out above.
        control.setStatus(statusAfterTheEdit);
        // Link the control to exactly the requested requirements, over every framework.
        ComplianceLinkReplacementInternal<ComplianceRequirement> requirementLinks =
                controlMapperHelper.replaceRequirements(control, requirementsTheControlServes);
        // Make the protected assets exactly the requested set; a foreign asset ID refuses the whole edit.
        ComplianceLinkReplacementInternal<ComplianceAsset> assetLinks = controlMapperHelper.replaceAssets(organizationId,
                control, request.assetIds());
        // Save at once, which bumps the version; a lost name race is answered as a taken name.
        ComplianceControl savedControl = saveControl(control, organizationId);
        // The score follows the controls, so it is recalculated only when one of its inputs changed.
        ComplianceScoreSnapshotEventType scoreEvent = recalculateWhenTheScoreInputsChanged(organizationId, user.getId(),
                weightOrCategoryChanged, outcomeChanged);
        // Answer with the same detail a read of the control returns.
        ComplianceControlDetailResponse updatedControl = controlQueryService.toDetailResponse(savedControl);
        // Record the edit with the score event it caused, or none, and the counts of its link replaces.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_UPDATED, controlId, organizationId, scoreEvent,
                requirementLinks.linked().size(), requirementLinks.added(), requirementLinks.removed(),
                assetLinks.linked().size(), assetLinks.added(), assetLinks.removed());
        return updatedControl;
    }

    /**
     * Records a control's outcome against the version the client read.
     *
     * Step 1 - Lock the score, load the control and check its version:
     * The scoring lock of {@link ComplianceScoreService#lockScore} orders this write
     * after any concurrent control write. A control that changed since the client read
     * it is refused with 409 by {@link ComplianceControlValidator#ensureVersion}.
     *
     * Step 2 - Set outcome and status and save:
     * Recording an outcome always sets the status it implies, also when the outcome
     * stays the same, so the list shows the control as handled. The status comes from
     * {@link ComplianceControlStatus#fromOutcome}. The save bumps the version.
     *
     * Step 3 - Recalculate when the outcome changed and answer:
     * The outcome feeds the score, so only a changed one recalculates it through
     * {@link ComplianceScoreService#recalculate}.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param user           the admin who records, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @param request        the outcome and the version it is based on
     * @return the updated control, as a {@link ComplianceControlDetailResponse} with its new version and
     *         requirement IDs
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no control with the ID
     * @throws ConflictException if the control changed since the client read it
     */
    @Override
    @Transactional
    public ComplianceControlDetailResponse setControlOutcome(User user, UUID organizationId, UUID controlId,
                                                             ComplianceControlOutcomeUpdateRequest request) {
        // Record who records which outcome on which version, so a refused write can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_OUTCOME_SETTING, user.getId(), controlId,
                organizationId, request.outcome(), request.version());
        // Take the organization's scoring lock, so this write waits for any control write in progress.
        complianceScoreService.lockScore(organizationId);
        // Load the control; a control of another organization reads as missing.
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);
        // The admin must have assessed the control as it is now; a change made since they loaded it is refused.
        controlValidator.ensureVersion(organizationId, control, request.version());
        // Only a changed outcome moves the score, so note whether it changes.
        boolean outcomeChanged = request.outcome() != control.getOutcome();
        // Recording an outcome always sets the status it implies, also for the same outcome, so the control shows
        // as handled.
        ComplianceControlStatus statusOfTheOutcome = ComplianceControlStatus.fromOutcome(request.outcome());
        // Store the outcome.
        control.setOutcome(request.outcome());
        // Store the status it implies.
        control.setStatus(statusOfTheOutcome);
        // Save at once, which bumps the version.
        ComplianceControl savedControl = controlRepository.saveAndFlush(control);
        // Re-recording the same outcome leaves the score as it is, so only a changed outcome recalculates it.
        recalculateWhenTheOutcomeChanged(organizationId, user.getId(), outcomeChanged);
        // Answer with the same detail a read of the control returns.
        ComplianceControlDetailResponse assessedControl = controlQueryService.toDetailResponse(savedControl);
        // Record the outcome, its status and whether it changed.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_OUTCOME_SET, controlId, organizationId,
                request.outcome(), statusOfTheOutcome, outcomeChanged);
        return assessedControl;
    }

    /**
     * Sets a control's workflow status against the version the client read.
     *
     * Step 1 - Lock the score, load the control and check its version:
     * No recalculation follows, but the lock still orders this write after a
     * concurrent scoring change, whose outcome it would otherwise overwrite. A control
     * that changed since the client read it is refused with 409 by
     * {@link ComplianceControlValidator#ensureVersion}.
     *
     * Step 2 - Set the status, save and answer:
     * The save bumps the version; the score does not change.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @param request        the status and the version it is based on
     * @return the updated control, as a {@link ComplianceControlDetailResponse} with its new version and
     *         requirement IDs
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no control with the ID
     * @throws ConflictException if the control changed since the client read it
     */
    @Override
    @Transactional
    public ComplianceControlDetailResponse setControlStatus(UUID organizationId, UUID controlId,
                                                            ComplianceControlStatusUpdateRequest request) {
        // Record which status is asked for on which version, so a refused write can be traced.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_STATUS_SETTING, controlId, organizationId,
                request.status(), request.version());
        // Take the organization's scoring lock, so this write cannot overwrite the outcome of a scoring change in
        // progress.
        complianceScoreService.lockScore(organizationId);
        // Load the control; a control of another organization reads as missing.
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);
        // The admin must have seen the control as it is now; a change made since they loaded it is refused.
        controlValidator.ensureVersion(organizationId, control, request.version());
        // Store the status; the score does not depend on it.
        control.setStatus(request.status());
        // Save at once, which bumps the version.
        ComplianceControl savedControl = controlRepository.saveAndFlush(control);
        // Answer with the same detail a read of the control returns.
        ComplianceControlDetailResponse controlWithItsNewStatus = controlQueryService.toDetailResponse(savedControl);
        // Record the new status.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_STATUS_SET, controlId, organizationId,
                request.status());
        return controlWithItsNewStatus;
    }

    /**
     * Deletes a control and recalculates the score. A delete needs no version: it
     * removes the control whatever its fields are.
     *
     * Step 1 - Lock the score and load the control:
     * The scoring lock of {@link ComplianceScoreService#lockScore} orders this delete
     * after any concurrent control write. {@link ComplianceControlValidator#ensureControlExists}
     * answers a control of another organization as missing.
     *
     * Step 2 - Delete and flush:
     * The control is deleted and the delete is flushed at once, so the recalculation
     * that follows no longer sees it. Its requirement links go with it through the
     * foreign key.
     *
     * Step 3 - Recalculate and log:
     * Removing a control changes the weight the score is computed over, so the score is
     * recalculated through {@link ComplianceScoreService#recalculate} with
     * {@link ComplianceScoreSnapshotEventType#CONTROL_DELETED}, and the delete is logged.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param user           the admin who deletes, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @param request        the new fields, the full sets of requirement and asset IDs and the version they are
     *                       based on
     * @return the updated control, as a {@link ComplianceControlDetailResponse} with its new version and
     *         link IDs
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no control with the ID
     */
    @Override
    @Transactional
    public void deleteControl(User user, UUID organizationId, UUID controlId) {
        // Record who deletes which control, so a missing control can be traced to its request.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_DELETING, user.getId(), controlId, organizationId);
        // Take the organization's scoring lock, so this delete waits for any control write in progress.
        complianceScoreService.lockScore(organizationId);
        // Load the control; a control of another organization reads as missing.
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);
        // Delete the control; its requirement links go with it through the foreign key.
        controlRepository.delete(control);
        // Flush at once, so the recalculation that follows no longer sees the control.
        controlRepository.flush();
        // Removing a control changes the weight the score is computed over, so the score is recalculated.
        complianceScoreService.recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_DELETED, user.getId());
        // Record the delete.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_DELETED, controlId, organizationId);
    }

    /**
     * Purpose:
     * Picks the outcome a new control starts with.
     *
     * Bigger picture:
     * A new control is not assessed yet, so it starts as {@link ComplianceControlOutcome#TODO}
     * unless the admin already names its outcome in {@link #createControl}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param requested the outcome the request names, or null
     * @return the outcome the new control starts with
     */
    private static ComplianceControlOutcome chooseStartingOutcome(ComplianceControlOutcome requested) {
        // The admin already assessed the control, so their outcome is kept.
        if (requested != null) {
            return requested;
        }
        // Nobody assessed the control yet, so it waits to be done.
        return ComplianceControlOutcome.TODO;
    }

    /**
     * Purpose:
     * Picks the workflow status a new control starts with.
     *
     * Bigger picture:
     * The status normally follows the outcome through {@link ComplianceControlStatus#fromOutcome};
     * a status the admin names in {@link #createControl} wins over that default.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param requested       the status the request names, or null
     * @param startingOutcome the outcome the new control starts with
     * @return the status the new control starts with
     */
    private static ComplianceControlStatus chooseStartingStatus(ComplianceControlStatus requested,
                                                                ComplianceControlOutcome startingOutcome) {
        // The admin chose a status on purpose, so it wins over the derived one.
        if (requested != null) {
            return requested;
        }
        // Otherwise the status is the one the outcome implies.
        return ComplianceControlStatus.fromOutcome(startingOutcome);
    }

    /**
     * Purpose:
     * Puts a new control together from the admin's fields and the values the server assigns.
     *
     * Bigger picture:
     * The mapper copies only the client's fields; the organization, number, key, outcome
     * and status are set by {@link #createControl}, so a client can never choose them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param request         the fields of the new control
     * @param organizationId  the organization of the request
     * @param number          the number taken from the organization's counter
     * @param key             the key built from prefix and number
     * @param startingOutcome the outcome the control starts with
     * @param startingStatus  the status the control starts with
     * @return the unsaved control
     */
    private ComplianceControl buildNewControl(ComplianceControlCreateRequest request, UUID organizationId, int number,
                                              String key, ComplianceControlOutcome startingOutcome,
                                              ComplianceControlStatus startingStatus) {
        ComplianceControl newControl = controlMapper.toEntity(request);
        newControl.setOrganizationId(organizationId);
        newControl.setNumber(number);
        newControl.setKey(key);
        newControl.setOutcome(startingOutcome);
        newControl.setStatus(startingStatus);
        return newControl;
    }

    /**
     * Purpose:
     * Picks the outcome of an edited control.
     *
     * Bigger picture:
     * An edit of the texts alone sends no outcome, so {@link #updateControl} keeps the
     * recorded one and the score does not silently drop.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param requested the outcome the request names, or null
     * @param recorded  the outcome stored now
     * @return the outcome after the edit
     */
    private static ComplianceControlOutcome chooseOutcomeAfterTheEdit(ComplianceControlOutcome requested,
                                                                      ComplianceControlOutcome recorded) {
        // The admin re-assessed the control, so their outcome replaces the recorded one.
        if (requested != null) {
            return requested;
        }
        // No outcome was sent, so the recorded one stays.
        return recorded;
    }

    /**
     * Purpose:
     * Tells whether an edit changes the weight or the category of a control.
     *
     * Bigger picture:
     * Both feed the score, so {@link #updateControl} recalculates it when either changes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param request the edit
     * @param control the control as stored now
     * @return true when the weight or the category changes
     */
    private static boolean isWeightOrCategoryChanged(ComplianceControlUpdateRequest request, ComplianceControl control) {
        return request.weight() != control.getWeight() || request.category() != control.getCategory();
    }

    /**
     * Purpose:
     * Works out the status of an edited control.
     *
     * Bigger picture:
     * The status the request names wins, a changed outcome derives a new one through
     * {@link ComplianceControlStatus#fromOutcome}, and otherwise the current status stays.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param requested      the status the request names, or null
     * @param outcome        the outcome after the edit
     * @param outcomeChanged whether the edit changes the outcome
     * @param current        the status stored now
     * @return the status after the edit
     */
    private static ComplianceControlStatus chooseStatusAfterTheEdit(ComplianceControlStatus requested,
                                                                    ComplianceControlOutcome outcome,
                                                                    boolean outcomeChanged,
                                                                    ComplianceControlStatus current) {
        // The admin chose a status on purpose, so it wins over any derived one.
        if (requested != null) {
            return requested;
        }
        // A new outcome means the control was re-assessed, so its status moves along with it.
        if (outcomeChanged) {
            return ComplianceControlStatus.fromOutcome(outcome);
        }
        // Nothing moved the status, so the current one stays.
        return current;
    }

    /**
     * Purpose:
     * Recalculates the score after an edit that changed one of its inputs, and names the
     * snapshot event it wrote.
     *
     * Bigger picture:
     * The Compliance Score always matches the controls, but an edit of texts, status or
     * links leaves it as it is, so {@link #updateControl} skips the recalculation and its
     * snapshot then. A weight or category change counts as
     * {@link ComplianceScoreSnapshotEventType#CONTROL_UPDATED} whether or not the outcome
     * changed with it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId          the organization of the request
     * @param userId                  the admin who edits, recorded on the score snapshot
     * @param weightOrCategoryChanged whether weight or category changed
     * @param outcomeChanged          whether the outcome changed
     * @return the snapshot event, or null when the score was not recalculated
     */
    private ComplianceScoreSnapshotEventType recalculateWhenTheScoreInputsChanged(UUID organizationId, UUID userId,
                                                                                 boolean weightOrCategoryChanged,
                                                                                 boolean outcomeChanged) {
        Optional<ComplianceScoreSnapshotEventType> scoreEvent = pickTheTrendEvent(weightOrCategoryChanged,
                outcomeChanged);
        // No score input changed, so the score and the trend stay as they are.
        if (scoreEvent.isEmpty()) {
            return null;
        }
        complianceScoreService.recalculate(organizationId, scoreEvent.get(), userId);
        return scoreEvent.get();
    }

    /**
     * Purpose:
     * Picks the snapshot event of an edit, or none when the edit leaves the score inputs alone.
     *
     * Bigger picture:
     * A weight or category change counts as {@link ComplianceScoreSnapshotEventType#CONTROL_UPDATED}
     * whether or not the outcome changed with it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-07
     * @param weightOrCategoryChanged whether weight or category changed
     * @param outcomeChanged          whether the outcome changed
     * @return the event, or empty when the score does not change
     */
    private static Optional<ComplianceScoreSnapshotEventType> pickTheTrendEvent(boolean weightOrCategoryChanged,
                                                                                boolean outcomeChanged) {
        // Weight and category are edited through the full update, so that event names the change in the trend.
        if (weightOrCategoryChanged) {
            return Optional.of(ComplianceScoreSnapshotEventType.CONTROL_UPDATED);
        }
        // Only the outcome changed: the trend records it as an outcome change.
        if (outcomeChanged) {
            return Optional.of(ComplianceScoreSnapshotEventType.CONTROL_OUTCOME_CHANGED);
        }
        // No score input changed.
        return Optional.empty();
    }

    /**
     * Purpose:
     * Recalculates the score after an outcome was recorded, when that outcome changed.
     *
     * Bigger picture:
     * Re-recording the same outcome in {@link #setControlOutcome} leaves the score as it
     * is, so the recalculation and its snapshot are skipped then.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param organizationId the organization of the request
     * @param userId         the admin who records, recorded on the score snapshot
     * @param outcomeChanged whether the outcome changed
     */
    private void recalculateWhenTheOutcomeChanged(UUID organizationId, UUID userId, boolean outcomeChanged) {
        // Only a changed outcome moves the score.
        if (outcomeChanged) {
            complianceScoreService.recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_OUTCOME_CHANGED,
                    userId);
        }
    }

    /**
     * Purpose:
     * Writes a control at once and turns a lost name race into the name conflict, so
     * an admin gets the same clear "name taken" answer whichever check caught it.
     *
     * Bigger picture:
     * A concurrent write that took the same name after the name check is caught here
     * and answered with the conflict the name check gives. Every other integrity
     * failure goes up as it is.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param control        the control to write
     * @param organizationId the organization of the request, for the log
     * @return the saved control, with its version bumped
     * @throws ConflictException {@link ExceptionDomainKazanError#STA_CONTROL_NAME_DUPLICATE} when the
     *         name constraint refuses the write
     */
    private ComplianceControl saveControl(ComplianceControl control, UUID organizationId) {
        // Flush at once, so a lost name race fails here, where we can translate it, and not later at commit.
        try {
            return controlRepository.saveAndFlush(control);
        } catch (DataIntegrityViolationException exception) {
            // Any other constraint is a real failure: it goes up unchanged instead of being reported as a taken name.
            if (!isNameConflict(exception)) {
                throw exception;
            }
            loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, ComplianceControlExceptionLogConstant.CONTROL_NAME_RACE_LOST,
                    control.getName(), organizationId, exception.getMostSpecificCause().getMessage());
            throw new ConflictException(ExceptionDomainKazanError.STA_CONTROL_NAME_DUPLICATE,
                    Map.of(ComplianceControlConstant.FIELD_NAME, control.getName()));
        }
    }

    /**
     * Purpose:
     * Tells whether an integrity failure is the unique constraint on organization and name.
     *
     * Bigger picture:
     * Only {@link ComplianceControlConstant#NAME_UNIQUE_CONSTRAINT} means a lost name
     * race; any other constraint of the control is a different failure and must not be
     * reported as a taken name. Used by {@link #saveControl}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param exception the integrity failure of the write
     * @return true when the name constraint refused the write
     */
    private static boolean isNameConflict(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        // Goal: answer a lost name race with the same 409 as the name check. The driver wraps the database error
        // in several exceptions, so we walk the cause chain down to the constraint violation.
        while (cause != null) {
            // The first constraint violation in the chain names the constraint the database refused.
            if (cause instanceof ConstraintViolationException violation) {
                return ComplianceControlConstant.NAME_UNIQUE_CONSTRAINT.equalsIgnoreCase(violation.getConstraintName());
            }
            cause = cause.getCause();
        }
        return false;
    }
}
