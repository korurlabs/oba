package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.service.ComplianceControlRequirementServiceLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlRequirementsRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlRequirementResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlRequirementService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Implements the links of an organization's controls to requirements.
 *
 * A replace touches only the requirements of the named framework: the control's
 * requirements of that framework that are not wanted are removed from its set,
 * the wanted ones are added, and links to other frameworks stay. The control is
 * loaded with a row lock, so two replaces of the same control run one after the
 * other. A control of another organization reads as missing. The organization
 * ADMIN role is checked once per request by the access interceptor.
 */
@Service
@RequiredArgsConstructor
public class ComplianceControlRequirementServiceImpl implements ComplianceControlRequirementService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceControlRequirementServiceImpl.class);

    private final ComplianceControlRepository controlRepository;
    private final ComplianceControlValidator controlValidator;
    private final ComplianceFrameworkValidator frameworkValidator;
    private final ComplianceFrameworkMapper frameworkMapper;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public List<ComplianceControlRequirementResponse> setControlRequirements(User user, UUID organizationId,
            UUID controlId, ComplianceControlRequirementsRequest request) {
        ComplianceControl control = controlValidator.ensureControlExistsForUpdate(organizationId, controlId);
        ComplianceFramework framework = frameworkValidator.ensureFrameworkExists(request.frameworkKey());

        // A LinkedHashSet collapses duplicate IDs and keeps the request's order.
        Set<UUID> wanted = new LinkedHashSet<>(request.requirementIds());
        List<ComplianceRequirement> requirements = frameworkValidator.ensureRequirementsInFramework(framework, wanted,
                controlId, organizationId);

        Set<UUID> kept = new LinkedHashSet<>();
        int removed = 0;
        Iterator<ComplianceRequirement> current = control.getRequirements().iterator();
        while (current.hasNext()) {
            ComplianceRequirement linked = current.next();
            if (!linked.getFramework().getId().equals(framework.getId())) {
                continue;
            }
            if (wanted.contains(linked.getId())) {
                kept.add(linked.getId());
            } else {
                current.remove();
                removed++;
            }
        }

        List<ComplianceRequirement> added = new ArrayList<>();
        for (ComplianceRequirement requirement : requirements) {
            if (!kept.contains(requirement.getId())) {
                added.add(requirement);
            }
        }
        control.getRequirements().addAll(added);
        controlRepository.save(control);

        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                ComplianceControlRequirementServiceLogConstant.CONTROL_REQUIREMENTS_SET, controlId, organizationId,
                framework.getKey(), added.size(), removed);

        return frameworkMapper.toControlRequirementResponses(requirements);
    }
}
