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
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlRequirementUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlRequirementResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapperHelper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapper;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRequirementLinkChange;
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
 * other, and a save based on another version than the stored one is refused, so
 * an admin never replaces links that someone else changed since. A control of
 * another organization reads as missing. The organization
 * ADMIN role is checked once per request by the access interceptor
 * ({@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor}).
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

    // Loads the organization's control with a row lock, or throws not found, and checks the client's version.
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
     * Replaces the control's requirement links within one framework. These links say
     * which requirements a control helps to meet, and they drive the requirement status.
     *
     * Step 1 - Load the locked control, check its version and load the framework:
     * The organization's control is read with a row lock through
     * {@link ComplianceControlValidator#ensureControlExistsForUpdate}, so two saves of the same
     * control's links run one after the other. The version the client read must be the
     * stored one, checked by {@link ComplianceControlValidator#ensureVersion}; a change
     * of the links bumps the version, so the second of two saves based on the same
     * version is refused with 409 instead of silently replacing the first one's links.
     * The framework is then resolved from its key by
     * {@link ComplianceFrameworkValidator#ensureFrameworkExists}.
     *
     * Step 2 - Resolve the wanted requirements:
     * {@link ComplianceControlMapperHelper#resolveRequirements} collapses duplicate
     * requirement IDs into one, and every ID must name a requirement of this framework;
     * otherwise the save is refused with the offending IDs.
     *
     * Step 3 - Replace the links and save:
     * One {@link ComplianceControlMapperHelper#replaceRequirements} call removes the
     * framework's links that are not wanted and adds the wanted ones that are missing;
     * links to other frameworks stay. The control is saved, and Hibernate bumps its
     * version on the flush when a link changed.
     *
     * Step 4 - Log and answer:
     * The counts of added and removed links are logged, and the control's
     * requirements in the framework are mapped by
     * {@link ComplianceFrameworkMapper#toControlRequirementResponses} in document order.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param user           the admin who saves
     * @param organizationId the organization of the request
     * @param controlId      the control
     * @param request        the framework, the requirement IDs and the version the client read
     * @return the control's requirements in that framework, in document order
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException if the control or the
     *         framework does not exist
     * @throws com.korur.oba.dojo.exception.internal.business.ConflictException if the control changed
     *         since the client read it
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException if a requirement ID
     *         names no requirement of the framework
     */
    @Override
    @Transactional
    public List<ComplianceControlRequirementResponse> setControlRequirements(User user, UUID organizationId,
            UUID controlId, ComplianceControlRequirementUpdateRequest request) {
        // 1. Load the locked control, check its version and load the framework
        ComplianceControl control = controlValidator.ensureControlExistsForUpdate(organizationId, controlId);
        controlValidator.ensureVersion(organizationId, control, request.version());
        ComplianceFramework framework = frameworkValidator.ensureFrameworkExists(request.frameworkKey());

        // 2. Resolve the wanted requirements
        List<ComplianceRequirement> requirements = controlMapperHelper.resolveRequirements(control, framework,
                request.requirementIds());

        // 3. Replace the framework's links and save
        ComplianceRequirementLinkChange change = controlMapperHelper.replaceRequirements(control, framework,
                requirements);
        controlRepository.save(control);

        // 4. Log the counts and return the framework's requirements
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE,
                ComplianceControlRequirementServiceLogConstant.CONTROL_REQUIREMENTS_SET, controlId, organizationId,
                framework.getKey(), change.added(), change.removed());

        return frameworkMapper.toControlRequirementResponses(requirements);
    }
}
