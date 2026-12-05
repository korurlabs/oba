package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.constant.service.ComplianceFrameworkServiceLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlRequirementsRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlRequirementResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRequirementRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlRequirementService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implements the links of an organization's controls to requirements.
 *
 * A replace touches only the requirements of the named framework: links that stay
 * keep their created_by, new ones get the caller, and missing ones are deleted.
 * Inserts skip a link that exists, so a concurrent replace that added it first is
 * not an error. A control of another organization reads as missing, and the
 * database refuses a link whose organization differs from the control's. The
 * organization ADMIN role is checked once per request by the access interceptor.
 */
@Service
@RequiredArgsConstructor
public class ComplianceControlRequirementServiceImpl implements ComplianceControlRequirementService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceControlRequirementServiceImpl.class);

    private final ComplianceControlRequirementRepository controlRequirementRepository;
    private final ComplianceRequirementRepository requirementRepository;
    private final ComplianceControlValidator controlValidator;
    private final ComplianceFrameworkValidator frameworkValidator;
    private final ComplianceFrameworkMapper frameworkMapper;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public List<ComplianceControlRequirementResponse> setControlRequirements(User user, UUID organizationId,
            UUID controlId, ComplianceControlRequirementsRequest request) {
        controlValidator.ensureControlExists(organizationId, controlId);
        ComplianceFramework framework = frameworkValidator.ensureFrameworkExists(request.frameworkKey());

        Set<UUID> wanted = new LinkedHashSet<>(request.requirementIds());
        List<ComplianceRequirement> requirements = new ArrayList<>();
        if (!wanted.isEmpty()) {
            requirements = requirementRepository.findByFrameworkIdAndIdInOrderBySortOrderAsc(framework.getId(), wanted);
        }
        if (requirements.size() != wanted.size()) {
            Set<UUID> unknown = new LinkedHashSet<>(wanted);
            for (ComplianceRequirement requirement : requirements) {
                unknown.remove(requirement.getId());
            }
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE,
                    ComplianceFrameworkExceptionLogConstant.REQUIREMENTS_NOT_IN_FRAMEWORK, framework.getKey(), unknown,
                    controlId, organizationId);
            throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_REQUIREMENT_NOT_IN_FRAMEWORK,
                    Map.of(ComplianceFrameworkConstant.FIELD_FRAMEWORK_KEY_VALUE, framework.getKey(),
                            ComplianceFrameworkConstant.FIELD_REQUIREMENT_IDS, List.copyOf(unknown)));
        }

        Set<UUID> current = new HashSet<>(controlRequirementRepository.findRequirementIds(organizationId, controlId,
                framework.getId()));
        Set<UUID> removed = new HashSet<>(current);
        removed.removeAll(wanted);
        if (!removed.isEmpty()) {
            controlRequirementRepository.deleteLinks(organizationId, controlId, removed);
        }
        int added = 0;
        for (UUID requirementId : wanted) {
            if (!current.contains(requirementId)) {
                added += controlRequirementRepository.insertIfAbsent(organizationId, controlId, requirementId,
                        user.getId());
            }
        }

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, ComplianceFrameworkServiceLogConstant.CONTROL_REQUIREMENTS_SET,
                controlId, organizationId, framework.getKey(), added, removed.size());

        return frameworkMapper.toControlRequirementResponses(requirements);
    }
}
