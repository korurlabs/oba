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
 * Validator for framework lookups by key, requirement lookups by ID, the
 * justification rule of applicability and the framework rule of control links.
 * Frameworks and requirements are global, so no lookup takes an organization; the
 * organization is passed only to be logged.
 */
@Component
@RequiredArgsConstructor
public class ComplianceFrameworkValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceFrameworkValidator.class);

    private final ComplianceFrameworkRepository frameworkRepository;
    private final ComplianceRequirementRepository requirementRepository;
    private final LoggingService loggingService;

    /**
     * Ensures a framework has this key, case ignored, and returns it.
     *
     * @param frameworkKey key of the framework
     * @return the framework
     * @throws NotFoundException if no framework has the key
     */
    public ComplianceFramework ensureFrameworkExists(String frameworkKey) {
        Optional<ComplianceFramework> framework = frameworkRepository.findByKeyIgnoreCase(frameworkKey.strip());
        if (framework.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    ComplianceFrameworkExceptionLogConstant.FRAMEWORK_NOT_FOUND, frameworkKey);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_FRAMEWORK_FOUND,
                    Map.of(ComplianceFrameworkConstant.FIELD_FRAMEWORK_KEY_VALUE, frameworkKey));
        }
        return framework.get();
    }

    /**
     * Ensures the requirement exists and returns it.
     *
     * @param requirementId ID of the requirement
     * @return the requirement
     * @throws NotFoundException if no requirement has the ID
     */
    public ComplianceRequirement ensureRequirementExists(UUID requirementId) {
        Optional<ComplianceRequirement> requirement = requirementRepository.findById(requirementId);
        if (requirement.isEmpty()) {
            loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                    ComplianceFrameworkExceptionLogConstant.REQUIREMENT_NOT_FOUND, requirementId);
            throw new NotFoundException(ExceptionDomainKazanError.NOT_COMPLIANCE_REQUIREMENT_FOUND,
                    Map.of(ComplianceFrameworkConstant.FIELD_REQUIREMENT_ID, requirementId));
        }
        return requirement.get();
    }

    /**
     * Ensures a requirement set as not applicable has a justification.
     *
     * @param applicable     whether the requirement applies
     * @param justification  the stripped justification, null when none or blank
     * @param requirementId  ID of the requirement, for the log
     * @param organizationId organization of the request, for the log
     * @throws ValidationException if the requirement does not apply and has no justification
     */
    public void validateJustification(boolean applicable, String justification, UUID requirementId,
                                      UUID organizationId) {
        if (applicable || justification != null) {
            return;
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceFrameworkExceptionLogConstant.JUSTIFICATION_REQUIRED, requirementId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_JUSTIFICATION_REQUIRED);
    }

    /**
     * Ensures every ID is a requirement of the framework and returns those
     * requirements in natural code order.
     *
     * @param framework      the framework the IDs must belong to
     * @param requirementIds the requirement IDs, without duplicates
     * @param controlId      ID of the control being linked, for the log
     * @param organizationId organization of the request, for the log
     * @return the requirements, in natural code order; empty for no IDs
     * @throws ValidationException if an ID is no requirement of the framework, naming the IDs
     */
    public List<ComplianceRequirement> ensureRequirementsInFramework(ComplianceFramework framework,
                                                                     Set<UUID> requirementIds, UUID controlId,
                                                                     UUID organizationId) {
        List<ComplianceRequirement> requirements = new ArrayList<>();
        if (requirementIds.isEmpty()) {
            return requirements;
        }
        requirements = requirementRepository.findByFramework_IdAndIdInOrderByCodeAsc(framework.getId(),
                requirementIds);
        if (requirements.size() == requirementIds.size()) {
            return requirements;
        }

        Set<UUID> unknown = new LinkedHashSet<>(requirementIds);
        for (ComplianceRequirement requirement : requirements) {
            unknown.remove(requirement.getId());
        }
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR,
                ComplianceFrameworkExceptionLogConstant.REQUIREMENTS_NOT_IN_FRAMEWORK, framework.getKey(), unknown,
                controlId, organizationId);
        throw new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_REQUIREMENT_NOT_IN_FRAMEWORK,
                Map.of(ComplianceFrameworkConstant.FIELD_FRAMEWORK_KEY_VALUE, framework.getKey(),
                        ComplianceFrameworkConstant.FIELD_REQUIREMENT_IDS, new ArrayList<>(unknown)));
    }
}
