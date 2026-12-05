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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlOutcomeRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlStatusRequest;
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
 * Implements writes to an organization's controls and keeps its compliance score in
 * step with them.
 *
 * Every write first takes the organization's scoring lock, and only then loads
 * the control. The control has no version column and is written with all its
 * columns, so a write that loaded the control before a concurrent scoring change
 * committed would put the old weight, category or outcome back without a
 * recalculation. Holding the lock first makes each write see the committed
 * control, which keeps the stored score equal to the formula over the committed
 * controls. Only creates, deletes and changes of weight, category or outcome
 * recalculate and may write a snapshot; text, sort order and status changes do
 * not.
 *
 * A create takes the next number from the organization's counter after the name
 * check, and the counter's upsert holds the settings row lock until the
 * transaction ends. The prefix is read only after that lock, so a prefix change
 * that committed first is used, and a create that fails rolls its number back.
 * The key is fixed at creation, so a later prefix change leaves it as it is, and
 * the counter never goes down, so a delete never frees a number.
 *
 * The organization ADMIN role is checked once per request by the access
 * interceptor, and a control of another organization reads as missing.
 */
@Service
@RequiredArgsConstructor
public class ComplianceControlServiceImpl implements ComplianceControlService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceControlServiceImpl.class);

    private final ComplianceControlRepository controlRepository;
    private final ComplianceControlMapper controlMapper;
    private final ComplianceControlValidator controlValidator;
    private final ComplianceScoreService complianceScoreService;
    private final ComplianceSettingService settingService;
    private final ComplianceSettingQueryService settingQueryService;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public ComplianceControlResponse createControl(User user, UUID organizationId, ComplianceControlRequest request) {
        complianceScoreService.lockScore(organizationId);
        controlValidator.ensureNameIsUnique(organizationId, request.name());

        int number = settingService.nextControlNumber(organizationId);
        String prefix = settingQueryService.getControlKeyPrefix(organizationId);
        // Locale.ROOT keeps the digits ASCII whatever the server's default locale.
        String key = String.format(Locale.ROOT, ComplianceControlConstant.KEY_FORMAT, prefix, number);

        ComplianceControlOutcome outcome = request.outcome() != null ? request.outcome() : ComplianceControlOutcome.TODO;
        ComplianceControlStatus status = request.status() != null
                ? request.status()
                : ComplianceControlStatus.fromOutcome(outcome);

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

    @Override
    @Transactional
    public ComplianceControlResponse updateControl(User user, UUID organizationId, UUID controlId,
            ComplianceControlRequest request) {
        complianceScoreService.lockScore(organizationId);
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);
        controlValidator.ensureNameIsUnique(organizationId, request.name(), controlId);

        // A missing outcome keeps the current one, so an edit of the texts alone
        // cannot reset a recorded outcome.
        ComplianceControlOutcome outcome = request.outcome() != null ? request.outcome() : control.getOutcome();
        boolean outcomeChanged = outcome != control.getOutcome();
        boolean weightOrCategoryChanged = !Objects.equals(request.weight(), control.getWeight())
                || request.category() != control.getCategory();
        ComplianceControlStatus status = resolveStatus(request.status(), outcome, outcomeChanged, control.getStatus());

        controlMapper.updateEntity(control, request);
        control.setOutcome(outcome);
        control.setStatus(status);
        control = saveControl(control, organizationId);

        Optional<ComplianceScoreSnapshotEventType> scoreEvent = scoreEvent(weightOrCategoryChanged, outcomeChanged);
        if (scoreEvent.isPresent()) {
            complianceScoreService.recalculate(organizationId, scoreEvent.get(), user.getId());
        }

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_UPDATED, controlId, organizationId,
                scoreEvent.orElse(null));

        return controlMapper.toResponse(control);
    }

    @Override
    @Transactional
    public ComplianceControlResponse setControlOutcome(User user, UUID organizationId, UUID controlId,
            ComplianceControlOutcomeRequest request) {
        complianceScoreService.lockScore(organizationId);
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);

        boolean outcomeChanged = request.outcome() != control.getOutcome();
        // Recording an outcome always sets the status it implies, also when the
        // outcome stays the same, so the list shows the control as handled.
        ComplianceControlStatus status = ComplianceControlStatus.fromOutcome(request.outcome());

        control.setOutcome(request.outcome());
        control.setStatus(status);
        control = controlRepository.saveAndFlush(control);

        if (outcomeChanged) {
            complianceScoreService.recalculate(organizationId, ComplianceScoreSnapshotEventType.CONTROL_OUTCOME_CHANGED,
                    user.getId());
        }

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_OUTCOME_SET, controlId, organizationId,
                request.outcome(), status, outcomeChanged);

        return controlMapper.toResponse(control);
    }

    @Override
    @Transactional
    public ComplianceControlResponse setControlStatus(UUID organizationId, UUID controlId,
            ComplianceControlStatusRequest request) {
        // No recalculation follows, but the lock still orders this write after a
        // concurrent scoring change, whose outcome it would otherwise overwrite.
        complianceScoreService.lockScore(organizationId);
        ComplianceControl control = controlValidator.ensureControlExists(organizationId, controlId);

        control.setStatus(request.status());
        control = controlRepository.saveAndFlush(control);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, CONTROL_STATUS_SET, controlId, organizationId,
                request.status());

        return controlMapper.toResponse(control);
    }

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
     * The status of an edited control: the one the request names wins, a changed
     * outcome derives a new one, and otherwise the current status stays.
     */
    private static ComplianceControlStatus resolveStatus(ComplianceControlStatus requested,
                                                       ComplianceControlOutcome outcome, boolean outcomeChanged,
                                                       ComplianceControlStatus current) {
        if (requested != null) {
            return requested;
        }
        return outcomeChanged ? ComplianceControlStatus.fromOutcome(outcome) : current;
    }

    /**
     * The snapshot event of an edit, or empty when the edit leaves the score
     * inputs alone. A weight or category change counts as an update whether or
     * not the outcome changed with it.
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
     * Writes a control at once, so a concurrent write that took the same name
     * after the name check is caught here and answered with the conflict the
     * name check gives. Every other integrity failure goes up as it is.
     *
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
     * Tells whether an integrity failure is the unique constraint on
     * organization and name, and not any other constraint of the control.
     */
    private static boolean isNameConflict(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                return ComplianceControlConstant.NAME_UNIQUE_CONSTRAINT.equalsIgnoreCase(violation.getConstraintName());
            }
            cause = cause.getCause();
        }
        return false;
    }
}
