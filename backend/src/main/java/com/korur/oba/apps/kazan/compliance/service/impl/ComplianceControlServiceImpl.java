package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceControlServiceLogConstant.*;

import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlCreateRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlOutcomeRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlStatusRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceScoreSnapshotEventType;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapper;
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
 * interceptor, and a control of another organization reads as missing.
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
     * The scoring lock orders this create after any concurrent control write, and the
     * name must be free in the organization.
     *
     * Step 2 - Take the number and build the key:
     * The organization's counter hands out the next number; the prefix is read after
     * that, so a prefix change that committed first is used.
     *
     * Step 3 - Default outcome and status:
     * A missing outcome starts as TODO, and a missing status follows from the outcome.
     *
     * Step 4 - Save, recalculate and answer:
     * The control is saved at version 0 and the score recalculated, since a new control
     * changes the weight the score is computed over.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user           the admin who creates, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param request        the fields of the new control
     * @return the created control
     */
    @Override
    @Transactional
    public ComplianceControlResponse createControl(User user, UUID organizationId,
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
        if (request.outcome() != null) {
            outcome = request.outcome();
        }
        ComplianceControlStatus status = ComplianceControlStatus.fromOutcome(outcome);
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

        return controlMapper.toResponse(control);
    }

    /**
     * Replaces the fields of a control against the version the client read.
     *
     * Step 1 - Lock the score, load the control and check version and name:
     * The scoring lock orders this edit after any concurrent control write. The
     * version the client read must be the stored one, otherwise someone changed the
     * control since and the edit is refused with 409. The new name must not belong to
     * another control of the organization.
     *
     * Step 2 - Work out outcome and status:
     * A missing outcome keeps the current one, so an edit of the texts alone cannot
     * reset a recorded outcome; the status follows {@link #resolveStatus}.
     *
     * Step 3 - Save:
     * The fields are copied onto the control and saved at once, which bumps the version.
     *
     * Step 4 - Recalculate when needed and answer:
     * Only a change of weight, category or outcome recalculates the score.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user           the admin who edits, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @param request        the new fields and the version they are based on
     * @return the updated control with its new version
     */
    @Override
    @Transactional
    public ComplianceControlResponse updateControl(User user, UUID organizationId, UUID controlId,
                                                   ComplianceControlUpdateRequest request) {
        // 1. Lock the score, load the control and check version and name
        complianceScoreService.lockScore(organizationId);
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);
        controlValidator.ensureVersion(organizationId, control, request.version());
        controlValidator.ensureNameIsUnique(organizationId, request.name(), controlId);

        // 2. Work out outcome and status
        ComplianceControlOutcome outcome = control.getOutcome();
        if (request.outcome() != null) {
            outcome = request.outcome();
        }
        boolean outcomeChanged = outcome != control.getOutcome();
        boolean weightOrCategoryChanged = !Objects.equals(request.weight(), control.getWeight())
                || request.category() != control.getCategory();
        ComplianceControlStatus status = resolveStatus(request.status(), outcome, outcomeChanged, control.getStatus());

        // 3. Save
        controlMapper.updateEntity(control, request);
        control.setOutcome(outcome);
        control.setStatus(status);
        control = saveControl(control, organizationId);

        // 4. Recalculate when needed and answer
        Optional<ComplianceScoreSnapshotEventType> scoreEvent = scoreEvent(weightOrCategoryChanged, outcomeChanged);
        ComplianceScoreSnapshotEventType loggedEvent = null;
        if (scoreEvent.isPresent()) {
            complianceScoreService.recalculate(organizationId, scoreEvent.get(), user.getId());
            loggedEvent = scoreEvent.get();
        }

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_UPDATED, controlId, organizationId, loggedEvent);

        return controlMapper.toResponse(control);
    }

    /**
     * Records a control's outcome against the version the client read.
     *
     * Step 1 - Lock the score, load the control and check its version:
     * A control that changed since the client read it is refused with 409.
     *
     * Step 2 - Set outcome and status and save:
     * Recording an outcome always sets the status it implies, also when the outcome
     * stays the same, so the list shows the control as handled. The save bumps the version.
     *
     * Step 3 - Recalculate when the outcome changed and answer:
     * The outcome feeds the score, so only a changed one recalculates it.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user           the admin who records, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @param request        the outcome and the version it is based on
     * @return the updated control with its new version
     */
    @Override
    @Transactional
    public ComplianceControlResponse setControlOutcome(User user, UUID organizationId, UUID controlId,
                                                       ComplianceControlOutcomeRequest request) {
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
        if (outcomeChanged) {
            complianceScoreService.recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_OUTCOME_CHANGED,
                    user.getId());
        }

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_OUTCOME_SET, controlId, organizationId,
                request.outcome(), status, outcomeChanged);

        return controlMapper.toResponse(control);
    }

    /**
     * Sets a control's workflow status against the version the client read.
     *
     * Step 1 - Lock the score, load the control and check its version:
     * No recalculation follows, but the lock still orders this write after a
     * concurrent scoring change, whose outcome it would otherwise overwrite. A control
     * that changed since the client read it is refused with 409.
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
     * @return the updated control with its new version
     */
    @Override
    @Transactional
    public ComplianceControlResponse setControlStatus(UUID organizationId, UUID controlId,
                                                      ComplianceControlStatusRequest request) {
        // 1. Lock the score, load the control and check its version
        complianceScoreService.lockScore(organizationId);
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);
        controlValidator.ensureVersion(organizationId, control, request.version());

        // 2. Set the status, save and answer
        control.setStatus(request.status());
        control = controlRepository.saveAndFlush(control);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_STATUS_SET, controlId, organizationId,
                request.status());

        return controlMapper.toResponse(control);
    }

    /**
     * Purpose:
     * Deletes a control and recalculates the score.
     *
     * Bigger picture:
     * A delete needs no version: it removes the control whatever its fields are, and
     * its requirement links go with it through the foreign key.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param user           the admin who deletes, recorded on the score snapshot
     * @param organizationId the organization of the request
     * @param controlId      the control
     */
    @Override
    @Transactional
    public void deleteControl(User user, UUID organizationId, UUID controlId) {
        complianceScoreService.lockScore(organizationId);
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);

        controlRepository.delete(control);
        controlRepository.flush();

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
        if (requested != null) {
            return requested;
        }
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
        if (weightOrCategoryChanged) {
            return Optional.of(ComplianceScoreSnapshotEventType.CONTROL_UPDATED);
        }
        if (outcomeChanged) {
            return Optional.of(ComplianceScoreSnapshotEventType.CONTROL_OUTCOME_CHANGED);
        }
        return Optional.empty();
    }

    /**
     * Purpose:
     * Writes a control at once and turns a lost name race into the name conflict.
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
     * @throws ConflictException STA_CONTROL_NAME_DUPLICATE when the name constraint refuses the write
     */
    private ComplianceControl saveControl(ComplianceControl control, UUID organizationId) {
        try {
            return controlRepository.saveAndFlush(control);
        } catch (DataIntegrityViolationException exception) {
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
     * Only that constraint means a lost name race; any other constraint of the control
     * is a different failure and must not be reported as a taken name.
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
