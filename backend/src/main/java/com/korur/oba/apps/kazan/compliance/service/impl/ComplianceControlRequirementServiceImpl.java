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
 * Purpose:
 * Implements {@link ComplianceControlRequirementService}: replaces the links of an
 * organization's control to the requirements of one framework.
 *
 * Bigger picture:
 * A replace touches only the requirements of the named framework: the control's
 * requirements of that framework that are not wanted are removed from its set,
 * the wanted ones are added, and links to other frameworks stay. The control is
 * loaded with a row lock, so two replaces of the same control run one after the
 * other. A control of another organization reads as missing. The organization
 * ADMIN role is checked once per request by the access interceptor.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Service
@RequiredArgsConstructor
public class ComplianceControlRequirementServiceImpl implements ComplianceControlRequirementService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceControlRequirementServiceImpl.class);

    // Saves the control with its changed requirement set.
    private final ComplianceControlRepository controlRepository;

    // Loads the organization's control with a row lock, or throws not found.
    private final ComplianceControlValidator controlValidator;

    // Resolves the framework and checks every requirement belongs to it.
    private final ComplianceFrameworkValidator frameworkValidator;

    // Maps the framework's requirements to the response rows.
    private final ComplianceFrameworkMapper frameworkMapper;

    // Records the number of links added and removed for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Steps:
     * 1. Load the organization's control with a row lock and resolve the framework.
     * 2. Collapse duplicate requirement IDs, keeping the request's order, and ensure
     *    every requirement belongs to the framework.
     * 3. Walk the control's current requirements of that framework: keep the wanted
     *    ones and remove the others. Requirements of other frameworks are skipped.
     * 4. Add the wanted requirements that were not linked yet and save the control.
     * 5. Log the counts and return the requirements in the framework, in document order.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @param request        the framework and the requirement IDs
     * @return the control's requirements in that framework, in document order
     */
    @Override
    @Transactional
    public List<ComplianceControlRequirementResponse> setControlRequirements(User user, UUID organizationId,
            UUID controlId, ComplianceControlRequirementsRequest request) {
        // 1. Load the locked control and the framework
        ComplianceControl control = controlValidator.ensureControlExistsForUpdate(organizationId, controlId);
        ComplianceFramework framework = frameworkValidator.ensureFrameworkExists(request.frameworkKey());

        // 2. Resolve the wanted requirements

        // A LinkedHashSet collapses duplicate IDs and keeps the request's order.
        Set<UUID> wanted = new LinkedHashSet<>(request.requirementIds());
        List<ComplianceRequirement> requirements = frameworkValidator.ensureRequirementsInFramework(framework, wanted,
                controlId, organizationId);

        // 3. Keep or remove the current links of this framework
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

        // 4. Add the new links and save
        List<ComplianceRequirement> added = new ArrayList<>();
        for (ComplianceRequirement requirement : requirements) {
            if (!kept.contains(requirement.getId())) {
                added.add(requirement);
            }
        }
        control.getRequirements().addAll(added);
        controlRepository.save(control);

        // 5. Log the counts and return the framework's requirements
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                ComplianceControlRequirementServiceLogConstant.CONTROL_REQUIREMENTS_SET, controlId, organizationId,
                framework.getKey(), added.size(), removed);

        return frameworkMapper.toControlRequirementResponses(requirements);
    }
}
