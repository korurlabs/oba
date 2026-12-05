package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.service.ComplianceFrameworkServiceLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceApplicabilityRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceApplicabilityRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceApplicabilityService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRequirementQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implements the applicability of requirements to an organization.
 *
 * The row is written with one upsert, so two first saves at once cannot collide,
 * and it is kept when a requirement is set back to applicable. The organization
 * ADMIN role is checked once per request by the access interceptor.
 */
@Service
@RequiredArgsConstructor
public class ComplianceApplicabilityServiceImpl implements ComplianceApplicabilityService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceApplicabilityServiceImpl.class);

    private final ComplianceApplicabilityRepository applicabilityRepository;
    private final ComplianceRequirementQueryService requirementQueryService;
    private final ComplianceFrameworkValidator frameworkValidator;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public ComplianceRequirementResponse setApplicability(User user, UUID organizationId, UUID requirementId,
                                                          ComplianceApplicabilityRequest request) {
        ComplianceRequirement requirement = frameworkValidator.ensureRequirementExists(requirementId);

        boolean applicable = request.applicable();
        String justification = null;
        if (request.justification() != null && !request.justification().isBlank()) {
            justification = request.justification().strip();
        }
        if (!applicable && justification == null) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    ComplianceFrameworkExceptionLogConstant.JUSTIFICATION_REQUIRED, requirementId, organizationId);
            throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_JUSTIFICATION_REQUIRED);
        }

        applicabilityRepository.upsert(organizationId, requirementId, applicable, justification, user.getId());

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ComplianceFrameworkServiceLogConstant.APPLICABILITY_SET,
                requirementId, organizationId, applicable);

        return requirementQueryService.toRow(organizationId, requirement);
    }
}
