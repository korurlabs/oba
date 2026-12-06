package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.service.ComplianceApplicabilityServiceLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceApplicabilityRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceApplicability;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceApplicabilityRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceApplicabilityService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRequirementQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Implements {@link ComplianceApplicabilityService}: stores whether a requirement
 * applies to an organization, with its justification.
 *
 * Bigger picture:
 * The first save inserts the row unless it exists, so two first saves at once
 * cannot collide; a later save locks the row and updates it, so auditing sets
 * updatedAt. The row is kept when a requirement is set back to applicable. The
 * organization ADMIN role is checked once per request by the access interceptor.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class ComplianceApplicabilityServiceImpl implements ComplianceApplicabilityService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceApplicabilityServiceImpl.class);

    // Inserts, locks and updates the organization's applicability rows.
    private final ComplianceApplicabilityRepository applicabilityRepository;

    // Builds the recomputed row the save answers with.
    private final ComplianceRequirementQueryService requirementQueryService;

    // Checks that the requirement exists and that a not applicable one is justified.
    private final ComplianceFrameworkValidator frameworkValidator;

    // Records each saved decision for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Saves the organization's decision on whether a requirement applies, with its justification.
     *
     * Step 1 - Ensure the requirement exists:
     * The requirement is read by ID through the framework validator. An ID that names
     * no requirement fails with not found before anything is written.
     *
     * Step 2 - Normalise and validate the justification:
     * A blank justification counts as none and a filled one is stripped, so surrounding
     * spaces never reach the record. A requirement set as not applicable must have a
     * justification, as ISO/IEC 27001 6.1.3 d asks; an applicable one may carry one as
     * the reason for inclusion, and saving it without one clears the stored text.
     *
     * Step 3 - Insert the row, or lock and update the existing one:
     * The first save inserts the organization's row unless it exists, so two first saves
     * at once cannot collide. When the row exists it is read with a row lock, so a
     * concurrent save of the same requirement waits, and applicable, the justification and
     * the last editor are updated. If the row was deleted between the insert and the
     * lock, the save is logged and refused with not found instead of answering success
     * for a decision that was never stored.
     *
     * Step 4 - Log the decision and return the recomputed row:
     * The decision is logged with the requirement, the organization and the value, and
     * the requirement's row is recomputed so the client shows the new status at once.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param requirementId  the requirement
     * @param request        applicable and the justification
     * @return the requirement's recomputed row
     * @throws NotFoundException if the requirement does not exist, or its existing row vanished before the lock
     */
    @Override
    @Transactional
    public ComplianceRequirementResponse setApplicability(User user, UUID organizationId, UUID requirementId,
                                                          ComplianceApplicabilityRequest request) {
        // 1. Ensure the requirement exists
        ComplianceRequirement requirement = frameworkValidator.ensureRequirementExists(requirementId);

        // 2. Normalise and validate the justification
        boolean applicable = request.applicable();
        String justification = null;
        if (request.justification() != null && !request.justification().isBlank()) {
            justification = request.justification().strip();
        }
        frameworkValidator.validateJustification(applicable, justification, requirementId, organizationId);

        // 3. Insert the row, or lock and update the existing one
        boolean inserted = applicabilityRepository.insertIfAbsent(organizationId, requirementId, applicable,
                justification, user.getId()) > 0;
        if (!inserted) {
            // The row exists: lock it so a concurrent save of the same requirement waits, then update it.
            Optional<ComplianceApplicability> existing = applicabilityRepository.findForUpdate(organizationId,
                    requirementId);
            if (existing.isEmpty()) {
                // The row was deleted between the insert and the lock: refuse instead of answering success unsaved.
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                        ComplianceFrameworkExceptionLogConstant.APPLICABILITY_ROW_VANISHED, requirementId,
                        organizationId);
                throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_REQUIREMENT_FOUND,
                        Map.of(ComplianceFrameworkConstant.FIELD_REQUIREMENT_ID, requirementId));
            }
            ComplianceApplicability row = existing.get();
            row.setApplicable(applicable);
            row.setJustification(justification);
            row.setUpdatedBy(user);
            applicabilityRepository.saveAndFlush(row);
        }

        // 4. Log the decision and return the recomputed row
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ComplianceApplicabilityServiceLogConstant.APPLICABILITY_SET,
                requirementId, organizationId, applicable);

        return requirementQueryService.toRow(organizationId, requirement);
    }
}
