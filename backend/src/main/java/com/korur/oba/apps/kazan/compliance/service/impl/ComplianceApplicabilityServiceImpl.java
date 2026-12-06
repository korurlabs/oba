package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.service.ComplianceApplicabilityServiceLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceApplicabilityRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceApplicability;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceApplicabilityRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceApplicabilityService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRequirementQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implements the applicability of requirements to an organization.
 *
 * The first save inserts the row unless it exists, so two first saves at once
 * cannot collide; a later save locks the row and updates it, so auditing sets
 * updatedAt. The row is kept when a requirement is set back to applicable. The organization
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
        frameworkValidator.validateJustification(applicable, justification, requirementId, organizationId);

        boolean inserted = applicabilityRepository.insertIfAbsent(organizationId, requirementId, applicable,
                justification, user.getId()) > 0;
        if (!inserted) {
            // The row exists: lock it so a concurrent save of the same requirement waits, then update it.
            Optional<ComplianceApplicability> existing = applicabilityRepository.findForUpdate(organizationId,
                    requirementId);
            if (existing.isPresent()) {
                ComplianceApplicability row = existing.get();
                row.setApplicable(applicable);
                row.setJustification(justification);
                row.setUpdatedBy(user);
                applicabilityRepository.saveAndFlush(row);
            }
        }

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ComplianceApplicabilityServiceLogConstant.APPLICABILITY_SET,
                requirementId, organizationId, applicable);

        return requirementQueryService.toRow(organizationId, requirement);
    }
}
