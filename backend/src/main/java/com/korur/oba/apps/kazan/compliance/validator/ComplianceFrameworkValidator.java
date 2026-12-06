package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkExceptionLogConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceFrameworkRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Checks {@link ComplianceFramework} lookups by key, {@link ComplianceRequirement}
 * lookups by ID, the justification rule of applicability and the framework rule of
 * control links.
 *
 * Bigger picture:
 * Keeps these business rules out of the applicability and control link services
 * ({@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceApplicabilityServiceImpl} and
 * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceControlRequirementServiceImpl}).
 * Frameworks and requirements are global, so no lookup takes an organization; the
 * organization is passed only to be logged.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Component
@RequiredArgsConstructor
public class ComplianceFrameworkValidator {

    // Tags every log line of this validator with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceFrameworkValidator.class);

    // Reads the frameworks named by key.
    private final ComplianceFrameworkRepository frameworkRepository;

    // Reads the requirements named by ID.
    private final ComplianceRequirementRepository requirementRepository;

    // Logs each refused check with the offending value.
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Ensures a framework has this key, case ignored, and returns it.
     *
     * Bigger picture:
     * Requests name a framework by its key, such as iso27001:2022, never by ID, so this
     * is the one place an unknown key becomes a not found error. Reads through
     * {@link ComplianceFrameworkRepository#findByKeyIgnoreCase}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param frameworkKey key of the framework
     * @return the framework
     * @throws NotFoundException if no framework has the key
     */
    public ComplianceFramework ensureFrameworkExists(String frameworkKey) {
        Optional<ComplianceFramework> framework = frameworkRepository.findByKeyIgnoreCase(frameworkKey.strip());
        // No framework has this key (for example a typo such as iso2701), so we log it and answer 404.
        // The client then shows "framework not found" instead of an empty list.
        if (framework.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    ComplianceFrameworkExceptionLogConstant.FRAMEWORK_NOT_FOUND, frameworkKey);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_FRAMEWORK_FOUND,
                    Map.of(ComplianceFrameworkConstant.FIELD_FRAMEWORK_KEY_VALUE, frameworkKey));
        }
        return framework.get();
    }

    /**
     * Purpose:
     * Ensures the requirement exists and returns it.
     *
     * Bigger picture:
     * Guards the applicability write of
     * {@link com.korur.oba.apps.kazan.compliance.service.impl.ComplianceApplicabilityServiceImpl}
     * against an ID that names no requirement.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param requirementId ID of the requirement
     * @return the requirement
     * @throws NotFoundException if no requirement has the ID
     */
    public ComplianceRequirement ensureRequirementExists(UUID requirementId) {
        Optional<ComplianceRequirement> requirement = requirementRepository.findById(requirementId);
        // The ID names no requirement, so we log it and answer 404.
        // Without this check the applicability save would fail later on the foreign key with an unclear error.
        if (requirement.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    ComplianceFrameworkExceptionLogConstant.REQUIREMENT_NOT_FOUND, requirementId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_REQUIREMENT_FOUND,
                    Map.of(ComplianceFrameworkConstant.FIELD_REQUIREMENT_ID, requirementId));
        }
        return requirement.get();
    }

    /**
     * Purpose:
     * Ensures a requirement set as not applicable has a justification.
     *
     * Bigger picture:
     * A Statement of Applicability must justify every exclusion, as ISO/IEC 27001
     * 6.1.3 d asks, so a not-applicable decision without a reason is refused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param applicable whether the requirement applies
     * @param justification the stripped justification, null when none or blank
     * @param requirementId ID of the requirement, for the log
     * @param organizationId organization of the request, for the log
     * @throws ValidationException if the requirement does not apply and has no justification
     */
    public void validateJustification(boolean applicable, String justification, UUID requirementId,
                                      UUID organizationId) {
        // Goal: the Statement of Applicability justifies every exclusion, as ISO/IEC 27001 6.1.3 d asks.
        // An applicable requirement needs no reason, and an excluded one with a reason passes, so we stop here.
        if (applicable || justification != null) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceFrameworkExceptionLogConstant.JUSTIFICATION_REQUIRED, requirementId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_JUSTIFICATION_REQUIRED);
    }

    /**
     * Purpose:
     * Ensures every ID is a requirement of the framework and returns those requirements
     * in natural code order.
     *
     * Bigger picture:
     * A control's links are replaced one framework at a time, so an ID of another
     * framework, or of no requirement, would link the wrong thing. The error names
     * every such ID so the client can mark them. Called by
     * {@link com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapperHelper#resolveRequirements}
     * and reads through {@link ComplianceRequirementRepository#findByFramework_IdAndIdInOrderByCodeAsc}.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param framework the framework the IDs must belong to
     * @param requirementIds the requirement IDs, without duplicates
     * @param controlId ID of the control being linked, for the log
     * @param organizationId organization of the request, for the log
     * @return the requirements, in natural code order; empty for no IDs
     * @throws ValidationException if an ID is no requirement of the framework, naming the IDs
     */
    public List<ComplianceRequirement> ensureRequirementsInFramework(ComplianceFramework framework,
                                                                     Set<UUID> requirementIds, UUID controlId,
                                                                     UUID organizationId) {
        // 1. Load the requirements of the framework among the IDs
        List<ComplianceRequirement> requirements = new ArrayList<>();

        // No IDs means the admin unticked every requirement of this framework. That is allowed,
        // so we return an empty list without a database round trip.
        if (requirementIds.isEmpty()) {
            return requirements;
        }
        requirements = requirementRepository.findByFramework_IdAndIdInOrderByCodeAsc(framework.getId(),
                requirementIds);

        // The query returns only requirements of this framework. If every ID came back, all IDs are valid.
        if (requirements.size() == requirementIds.size()) {
            return requirements;
        }

        // 2. Collect the IDs the framework does not have, in request order
        Set<UUID> unknown = new LinkedHashSet<>(requirementIds);

        // Goal: the error names exactly the IDs the client must fix, so the web page can mark them.
        // We start from all requested IDs and walk the requirements the query found.
        for (ComplianceRequirement requirement : requirements) {
            // A found requirement is valid, so we take its ID off the list; what remains is unknown.
            unknown.remove(requirement.getId());
        }

        // 3. Log and refuse, naming the unknown IDs
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceFrameworkExceptionLogConstant.REQUIREMENTS_NOT_IN_FRAMEWORK, framework.getKey(), unknown,
                controlId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_REQUIREMENT_NOT_IN_FRAMEWORK,
                Map.of(ComplianceFrameworkConstant.FIELD_FRAMEWORK_KEY_VALUE, framework.getKey(),
                        ComplianceFrameworkConstant.FIELD_REQUIREMENT_IDS, new ArrayList<>(unknown)));
    }
}
