package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.service.ComplianceControlRequirementServiceLogConstant;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlRequirementsRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlRequirementResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapperHelper;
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
 * the wanted ones are added, and links to other frameworks stay. Resolving the IDs
 * and changing the set is done by {@link ComplianceControlMapperHelper}. The control is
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

    // Resolves the framework from its key.
    private final ComplianceFrameworkValidator frameworkValidator;

    // Resolves the requested requirement IDs and applies them to the control's links.
    private final ComplianceControlMapperHelper controlMapperHelper;

    // Maps the framework's requirements to the response rows.
    private final ComplianceFrameworkMapper frameworkMapper;

    // Records the number of links added and removed for the audit trail of the logs.
    private final LoggingService loggingService;

    /**
     * Replaces the control's requirement links within one framework.
     *
     * Step 1 - Load the locked control and the framework:
     * The organization's control is read with a row lock, so two saves of the same
     * control's links run one after the other, and the framework is resolved from its key.
     *
     * Step 2 - Resolve the wanted requirements:
     * The mapper helper collapses duplicate requirement IDs into one, and every ID must
     * name a requirement of this framework; otherwise the save is refused with the
     * offending IDs.
     *
     * Step 3 - Keep or remove the current links of this framework:
     * The mapper helper walks the control's current requirements of the framework: the
     * wanted ones are kept and the others removed. Links to requirements of other frameworks are
     * skipped, since a save only ever covers one framework.
     *
     * Step 4 - Add the new links and save:
     * The wanted requirements that were not linked yet are added and the control is saved.
     *
     * Step 5 - Log and answer:
     * The counts of added and removed links are logged, and the control's
     * requirements in the framework are returned in document order.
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
        List<ComplianceRequirement> requirements = controlMapperHelper.resolveRequirements(control, framework,
                request.requirementIds());

        // 3. Remove the current links of this framework that are not wanted
        int removed = controlMapperHelper.removeUnwantedRequirements(control, framework, requirements);

        // 4. Add the new links and save
        int added = controlMapperHelper.addMissingRequirements(control, requirements);
        controlRepository.save(control);

        // 5. Log the counts and return the framework's requirements
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                ComplianceControlRequirementServiceLogConstant.CONTROL_REQUIREMENTS_SET, controlId, organizationId,
                framework.getKey(), added, removed);

        return frameworkMapper.toControlRequirementResponses(requirements);
    }
}
