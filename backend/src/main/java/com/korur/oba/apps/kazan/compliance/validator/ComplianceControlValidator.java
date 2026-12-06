package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceControlExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks control lookups by ID, the one-name-per-organization rule and the version a
 * write is based on, and turns a failed check into the error the client shows.
 *
 * Bigger picture:
 * Keeps these business rules out of the control services, which call it before
 * they write. Every lookup is scoped to the organization of the request.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 */
@Component
@RequiredArgsConstructor
public class ComplianceControlValidator {

    // Tags every log line of this validator with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceControlValidator.class);

    // Reads the controls the checks are about.
    private final ComplianceControlRepository controlRepository;

    // Logs each refused check with the organization and the offending value.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures the organization has the control and returns it.
     *
     * Bigger picture:
     * A control of another organization is a missing one, so its existence does not
     * leak to a caller of another organization.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId organization of the request
     * @param controlId ID of the control
     * @return the control
     * @throws NotFoundException if the organization has no control with the ID
     */
    public ComplianceControl ensureControlExists(UUID organizationId, UUID controlId) {
        return controlRepository.findByIdAndOrganizationId(controlId, organizationId)
                .orElseThrow(() -> {
                    loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                            ComplianceControlExceptionLogConstant.CONTROL_NOT_FOUND, controlId, organizationId);
                    return new NotFoundException(ExceptionDomainKazanError.NOT_CONTROL_FOUND,
                            Map.of(ComplianceControlConstant.FIELD_CONTROL_ID, controlId));
                });
    }

    /**
     * Purpose:
     * Ensures the organization has the control and returns it with a row lock held
     * until the transaction ends.
     *
     * Bigger picture:
     * Used by writes that must not interleave with another on the same control, such
     * as replacing its requirement links.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId organization of the request
     * @param controlId ID of the control
     * @return the locked control
     * @throws NotFoundException if the organization has no control with the ID
     */
    public ComplianceControl ensureControlExistsForUpdate(UUID organizationId, UUID controlId) {
        Optional<ComplianceControl> control = controlRepository.findByIdAndOrganizationIdForUpdate(controlId,
                organizationId);
        if (control.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    ComplianceControlExceptionLogConstant.CONTROL_NOT_FOUND, controlId, organizationId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_CONTROL_FOUND,
                    Map.of(ComplianceControlConstant.FIELD_CONTROL_ID, controlId));
        }
        return control.get();
    }

    /**
     * Purpose:
     * Ensures a client write of a control is based on the version stored now.
     *
     * Bigger picture:
     * Two admins can open the same control and save one after the other. Every client
     * write sends the version it read, from {@link ComplianceControl#getVersion()}; when
     * the stored version differs, someone changed the control since, and the write is
     * refused with 409 instead of overwriting that change unseen. The error values
     * carry the stored version, so the client can tell the user to reload. Imports and
     * other server-side writes do not call this check, since they read the control in
     * the same transaction they write it in.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param organizationId organization of the request, for the log
     * @param control the loaded control
     * @param version the version the client sent; never null, since the request requires it
     * @throws ConflictException with {@link ExceptionDomainKazanError#STA_COMPLIANCE_CONTROL_VERSION_OUTDATED} if
     *         the version differs from the stored one
     */
    public void ensureVersion(UUID organizationId, ComplianceControl control, Long version) {
        if (version.longValue() != control.getVersion()) {
            loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, ComplianceControlExceptionLogConstant.VERSION_OUTDATED,
                    control.getId(), organizationId, version, control.getVersion());
            Map<String, Object> errorValues = new HashMap<>();
            errorValues.put(ComplianceControlConstant.FIELD_CONTROL_ID, control.getId().toString());
            errorValues.put(ComplianceControlConstant.FIELD_VERSION, control.getVersion());
            throw new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_CONTROL_VERSION_OUTDATED, errorValues);
        }
    }

    /**
     * Purpose:
     * Ensures no control of the organization has the name yet, for a create.
     *
     * Bigger picture:
     * Gives the client a field error before the insert. The unique constraint on
     * (organization_id, name) backs this check against a concurrent write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId organization of the request
     * @param name name of the new control
     * @throws ConflictException if the organization already has a control with the name
     */
    public void ensureNameIsUnique(UUID organizationId, String name) {
        if (controlRepository.existsByOrganizationIdAndName(organizationId, name)) {
            throw nameTaken(organizationId, name);
        }
    }

    /**
     * Purpose:
     * Ensures no other control of the organization has the name, for an edit.
     *
     * Bigger picture:
     * The edited control itself is left out, so saving it without renaming it passes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId organization of the request
     * @param name new name of the control
     * @param controlId ID of the control being edited, which may keep its name
     * @throws ConflictException if another control of the organization has the name
     */
    public void ensureNameIsUnique(UUID organizationId, String name, UUID controlId) {
        if (controlRepository.existsByOrganizationIdAndNameAndIdNot(organizationId, name, controlId)) {
            throw nameTaken(organizationId, name);
        }
    }

    /**
     * Purpose:
     * Logs a taken name and builds the conflict the client shows on the name field.
     *
     * Bigger picture:
     * Shared by the create and the edit check, so both refuse a taken name the same way.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-05
     * @updated 2026-12-06
     * @param organizationId organization of the request
     * @param name the taken name
     * @return the conflict to throw
     */
    private ConflictException nameTaken(UUID organizationId, String name) {
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceControlExceptionLogConstant.CONTROL_NAME_DUPLICATE, name, organizationId);
        return new ConflictException(ExceptionDomainKazanError.STA_CONTROL_NAME_DUPLICATE,
                Map.of(ComplianceControlConstant.FIELD_NAME, name));
    }
}
