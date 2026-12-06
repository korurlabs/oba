package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceControlServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlOutcomeUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlStatusUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlDetailResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreSnapshotEventType;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceScoreService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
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
 * check, and the counter's upsert holds the settings row lock until the transaction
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
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class ComplianceControlServiceImpl implements ComplianceControlService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceControlServiceImpl.class);

    // Saves and deletes the controls.
    private final ComplianceControlRepository controlRepository;

    // Copies the client's fields onto a control and shapes the response.
    private final ComplianceControlMapper controlMapper;

    // Resolves the requirement IDs of an update and replaces the control's requirement links with them.
    private final ComplianceControlMapperHelper controlMapperHelper;

    // Loads the organization's control and checks its name and the client's version.
    private final ComplianceControlValidator controlValidator;

    // Takes the organization's scoring lock and recalculates the score after a scoring change.
    private final ComplianceScoreService complianceScoreService;

    // Hands out the next control number from the organization's counter.
    private final ComplianceSettingService settingService;

    // Reads the key prefix in force for a new control.
    private final ComplianceSettingQueryService settingQueryService;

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
     * {@link ComplianceSettingService#nextControlNumber}; the prefix is read after that
     * through {@link ComplianceSettingQueryService#getControlKeyPrefix}, so a prefix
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
     * @updated 2026-12-06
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
        // 1. Lock the score and check the name
        complianceScoreService.lockScore(organizationId);
        controlValidator.ensureNameIsUnique(organizationId, request.name());

        // 2. Take the number and build the key
        int number = settingService.nextControlNumber(organizationId);
        String prefix = settingQueryService.getControlKeyPrefix(organizationId);
        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        String key = String.format(Locale.ROOT, ComplianceControlConstant.KEY_FORMAT, prefix, number);

        // 3. Default outcome and status
        ComplianceControlOutcome outcome = ComplianceControlOutcome.TODO;
        // A new control is not assessed yet, so it starts as TODO unless the admin already names its outcome.
        if (request.outcome() != null) {
            outcome = request.outcome();
        }
        ComplianceControlStatus status = ComplianceControlStatus.fromOutcome(outcome);
        // The status normally follows the outcome; a status the admin names explicitly wins over that default.
        if (request.status() != null) {
            status = request.status();
        }

        // 4. Save, recalculate and answer
        ComplianceControl control = controlMapper.toEntity(request);
        control.setOrganizationId(organizationId);
        control.setNumber(number);
        control.setKey(key);
        control.setOutcome(outcome);
        control.setStatus(status);
        control = saveControl(control, organizationId);

        complianceScoreService.recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_CREATED, user.getId());

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_CREATED, control.getId(), organizationId, key,
                control.getWeight(), control.getCategory(), outcome, status);

        return controlMapper.toDetailResponse(control, sortedRequirementIds(control));
    }

    /**
     * Replaces the fields and the requirement links of a control against the version the client read.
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
     * reset a recorded outcome; the status follows {@link #resolveStatus}.
     *
     * Step 3 - Save:
     * The fields are copied onto the control by {@link ComplianceControlMapper#updateEntity},
     * the requirement links are set to the full requested set by one
     * {@link ComplianceControlMapperHelper#replaceRequirements} call, over every
     * framework, and the control is saved at once through {@link #saveControl}, which
     * bumps the version. Requirement links do not take part in the score.
     *
     * Step 4 - Recalculate when needed and answer:
     * Only a change of weight, category or outcome recalculates the score; {@link #scoreEvent}
     * picks the snapshot event, or none when the score inputs stayed the same.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user           the admin who edits, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @param request        the new fields, the full set of requirement IDs and the version they are based on
     * @return the updated control, as a {@link ComplianceControlDetailResponse} with its new version and
     *         requirement IDs
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no control with the ID
     * @throws ConflictException if the control changed since the client read it, or another control
     *         has the name
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if a requirement ID
     *         names no requirement
     */
    @Override
    @Transactional
    public ComplianceControlDetailResponse updateControl(User user, UUID organizationId, UUID controlId,
                                                         ComplianceControlUpdateRequest request) {
        // 1. Lock the score, load the control, check version and name, resolve the requirements
        complianceScoreService.lockScore(organizationId);
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);
        controlValidator.ensureVersion(organizationId, control, request.version());
        controlValidator.ensureNameIsUnique(organizationId, request.name(), controlId);
        List<ComplianceRequirement> requirements = controlMapperHelper.resolveRequirements(control,
                request.requirementIds());

        // 2. Work out outcome and status
        ComplianceControlOutcome outcome = control.getOutcome();
        // An edit of the texts alone sends no outcome; keep the recorded one so the score does not silently drop.
        if (request.outcome() != null) {
            outcome = request.outcome();
        }
        boolean outcomeChanged = outcome != control.getOutcome();
        boolean weightOrCategoryChanged = request.weight() != control.getWeight()
                || request.category() != control.getCategory();
        ComplianceControlStatus status = resolveStatus(request.status(), outcome, outcomeChanged, control.getStatus());

        // 3. Copy the fields, replace the requirement links and save
        controlMapper.updateEntity(control, request);
        control.setOutcome(outcome);
        control.setStatus(status);
        controlMapperHelper.replaceRequirements(control, requirements);
        control = saveControl(control, organizationId);

        // 4. Recalculate when needed and answer
        Optional<ComplianceScoreSnapshotEventType> scoreEvent = scoreEvent(weightOrCategoryChanged, outcomeChanged);
        ComplianceScoreSnapshotEventType loggedEvent = null;
        // Goal: the Compliance Score always matches the controls. Recalculate only when a formula input changed.
        if (scoreEvent.isPresent()) {
            complianceScoreService.recalculate(organizationId, scoreEvent.get(), user.getId());
            loggedEvent = scoreEvent.get();
        }

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_UPDATED, controlId, organizationId, loggedEvent);

        return controlMapper.toDetailResponse(control, sortedRequirementIds(control));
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
     * @updated 2026-12-06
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
        // 1. Lock the score, load the control and check its version
        complianceScoreService.lockScore(organizationId);
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);
        controlValidator.ensureVersion(organizationId, control, request.version());

        // 2. Set outcome and status and save
        boolean outcomeChanged = request.outcome() != control.getOutcome();
        ComplianceControlStatus status = ComplianceControlStatus.fromOutcome(request.outcome());

        control.setOutcome(request.outcome());
        control.setStatus(status);
        control = controlRepository.saveAndFlush(control);

        // 3. Recalculate when the outcome changed and answer

        // Re-recording the same outcome leaves the score as it is, so we skip the recalculation and its snapshot.
        if (outcomeChanged) {
            complianceScoreService.recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_OUTCOME_CHANGED,
                    user.getId());
        }

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_OUTCOME_SET, controlId, organizationId,
                request.outcome(), status, outcomeChanged);

        return controlMapper.toDetailResponse(control, sortedRequirementIds(control));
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
     * @updated 2026-12-06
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
        // 1. Lock the score, load the control and check its version
        complianceScoreService.lockScore(organizationId);
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);
        controlValidator.ensureVersion(organizationId, control, request.version());

        // 2. Set the status, save and answer
        control.setStatus(request.status());
        control = controlRepository.saveAndFlush(control);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_STATUS_SET, controlId, organizationId,
                request.status());

        return controlMapper.toDetailResponse(control, sortedRequirementIds(control));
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
     * @updated 2026-12-06
     * @param user           the admin who deletes, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the organization has
     *         no control with the ID
     */
    @Override
    @Transactional
    public void deleteControl(User user, UUID organizationId, UUID controlId) {
        // 1. Lock the score and load the control
        complianceScoreService.lockScore(organizationId);
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);

        // 2. Delete and flush
        controlRepository.delete(control);
        controlRepository.flush();

        // 3. Recalculate and log
        complianceScoreService.recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_DELETED, user.getId());

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_DELETED, controlId, organizationId);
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
     * @updated 2026-12-06
     * @param requested      the status the request names, or null
     * @param outcome        the outcome after the edit
     * @param outcomeChanged whether the edit changes the outcome
     * @param current        the status stored now
     * @return the status after the edit
     */
    private static ComplianceControlStatus resolveStatus(ComplianceControlStatus requested,
                                                         ComplianceControlOutcome outcome, boolean outcomeChanged,
                                                         ComplianceControlStatus current) {
        // The admin chose a status on purpose, so it wins over any derived one.
        if (requested != null) {
            return requested;
        }
        // A new outcome means the control was re-assessed, so its status moves along with it.
        if (outcomeChanged) {
            return ComplianceControlStatus.fromOutcome(outcome);
        }
        return current;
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
     * @updated 2026-12-06
     * @param weightOrCategoryChanged whether weight or category changed
     * @param outcomeChanged          whether the outcome changed
     * @return the event, or empty when the score does not change
     */
    private static Optional<ComplianceScoreSnapshotEventType> scoreEvent(boolean weightOrCategoryChanged,
                                                                         boolean outcomeChanged) {
        // Weight and category are edited through the full update, so that event names the change in the trend.
        if (weightOrCategoryChanged) {
            return Optional.of(ComplianceScoreSnapshotEventType.CONTROL_UPDATED);
        }
        // Only the outcome changed: the trend records it as an outcome change.
        if (outcomeChanged) {
            return Optional.of(ComplianceScoreSnapshotEventType.CONTROL_OUTCOME_CHANGED);
        }
        return Optional.empty();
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

    /**
     * Purpose:
     * Lists the IDs of a control's linked requirements, sorted by their text form, for its
     * {@link ComplianceControlDetailResponse}.
     *
     * Bigger picture:
     * Fills {@link ComplianceControlDetailResponse#requirementIds()} through
     * {@link ComplianceControlMapper#toDetailResponse}, so every write answers with the links as they now are. The text order is the order
     * PostgreSQL gives UUIDs (Java's {@link UUID#compareTo} compares signed numbers and
     * differs), so a client that sorts the same way sees an unchanged set as an unchanged
     * list. A missing set reads as no links, so the answer is never null and a client can
     * always send it back.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param control the control, with its requirement set still loadable in this transaction
     * @return the requirement IDs, sorted; empty when the control serves none
     */
    private static List<UUID> sortedRequirementIds(ComplianceControl control) {
        List<UUID> requirementIds = new ArrayList<>();
        // A control built without its link set serves no requirement, so the answer is an empty list, never null.
        if (control.getRequirements() == null) {
            return requirementIds;
        }

        Map<String, UUID> sorted = new TreeMap<>();
        // Goal: a stable order the edit screen can compare with what it sends back. We file each linked
        // requirement's ID under its text, and the tree map keeps the texts sorted.
        for (ComplianceRequirement requirement : control.getRequirements()) {
            sorted.put(requirement.getId().toString(), requirement.getId());
        }
        requirementIds.addAll(sorted.values());
        return requirementIds;
    }
}
