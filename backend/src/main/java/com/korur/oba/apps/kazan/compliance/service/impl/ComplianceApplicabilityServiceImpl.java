package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.service.ComplianceApplicabilityServiceLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceApplicabilityUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementDetailResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceApplicabilityRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceApplicabilityService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRequirementQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;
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
 * Every save is one upsert through {@link ComplianceApplicabilityRepository#upsert}:
 * the first save inserts the row, a later one updates it and sets updatedAt, and two
 * saves at once cannot collide. The row is kept when a requirement is set back to
 * applicable, so the Statement of Applicability keeps who decided and when. The
 * organization ADMIN role is checked once per request by the access interceptor
 * ({@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor}).
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@Service
@RequiredArgsConstructor
public class ComplianceApplicabilityServiceImpl implements ComplianceApplicabilityService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceApplicabilityServiceImpl.class);

    // Inserts or updates the organization's applicability row in one statement.
    private final ComplianceApplicabilityRepository applicabilityRepository;

    // Builds the recomputed row the save answers with.
    private final ComplianceRequirementQueryService requirementQueryService;

    // Checks that the requirement exists and that a not applicable one is justified.
    private final ComplianceFrameworkValidator frameworkValidator;

    // Records each saved decision for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Saves the organization's decision on whether a requirement applies, with its
     * justification. This decision is one row of the Statement of Applicability.
     *
     * Step 1 - Ensure the requirement exists:
     * The requirement is read by ID through
     * {@link ComplianceFrameworkValidator#ensureRequirementExists}. An ID that names
     * no requirement fails with not found before anything is written.
     *
     * Step 2 - Normalise and validate the justification:
     * A blank justification counts as none and a filled one is stripped, so surrounding
     * spaces never reach the record. A requirement set as not applicable must have a
     * justification, as ISO/IEC 27001 6.1.3 d asks; an applicable one may carry one as
     * the reason for inclusion, and saving it without one clears the stored text. The
     * rule is checked by {@link ComplianceFrameworkValidator#validateJustification}.
     *
     * Step 3 - Insert or update the row:
     * One native upsert, {@link ComplianceApplicabilityRepository#upsert}, inserts the
     * organization's row, or updates applicable, the
     * justification, the last editor and updated_at of the existing one. PostgreSQL
     * locks the row it updates, so a concurrent save of the same requirement waits and
     * the last save wins.
     *
     * Step 4 - Return the recomputed row and log the decision:
     * The requirement's row is recomputed by {@link ComplianceRequirementQueryService#toDetail}
     * so the client shows the new status at once, and the decision is logged with the
     * requirement, the organization and the value.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param requirementId  the requirement
     * @param request        applicable and the justification
     * @return the requirement's recomputed {@link ComplianceRequirementDetailResponse}
     * @throws NotFoundException if the requirement does not exist
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if a not applicable
     *         requirement has no justification
     */
    @Override
    @Transactional
    public ComplianceRequirementDetailResponse setApplicability(User user, UUID organizationId, UUID requirementId,
                                                                ComplianceApplicabilityUpdateRequest request) {
        // Record who decides on which requirement, so a disputed decision can be traced to its request.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ComplianceApplicabilityServiceLogConstant.APPLICABILITY_SETTING,
                user.getId(), requirementId, organizationId, request.applicable());
        // The decision belongs to a requirement of the catalogue, so an unknown one fails before anything is written.
        ComplianceRequirement requirement = frameworkValidator.ensureRequirementExists(requirementId);
        // The Statement of Applicability shows a clean reason or none, so blank counts as none and spaces go.
        String justification = cleanTheJustification(request.justification());
        // A requirement set as not applicable must say why, as ISO/IEC 27001 6.1.3 d asks.
        frameworkValidator.validateJustification(request.applicable(), justification, requirementId, organizationId);
        // Insert or update the organization's decision in one statement; of two saves at once, the last wins.
        applicabilityRepository.upsert(organizationId, requirementId, request.applicable(), justification, user.getId());
        // Recompute the requirement's row, so the client shows the new status at once.
        ComplianceRequirementDetailResponse requirementWithItsNewStatus = requirementQueryService.toDetail(organizationId,
                requirement);
        // Record the decision for the audit trail of the Statement of Applicability.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ComplianceApplicabilityServiceLogConstant.APPLICABILITY_SET,
                requirementId, organizationId, request.applicable());
        return requirementWithItsNewStatus;
    }

    /**
     * Purpose:
     * Cleans the justification of an applicability decision.
     *
     * Bigger picture:
     * The Statement of Applicability shows a clean reason or none: a blank text counts as
     * no reason, and a filled one loses its surrounding spaces before the not-applicable
     * check of {@link #setApplicability} reads it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param justification the justification the admin sent, or null
     * @return the stripped justification, or null when none was given
     */
    private static String cleanTheJustification(String justification) {
        // No text, or only spaces, counts as no reason.
        if (justification == null || justification.isBlank()) {
            return null;
        }
        // A real reason is kept without its surrounding spaces.
        return justification.strip();
    }
}
