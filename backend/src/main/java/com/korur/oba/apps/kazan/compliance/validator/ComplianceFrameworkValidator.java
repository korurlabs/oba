package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Map;
import java.util.Optional;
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
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Validator for framework lookups by key and requirement lookups by ID. Both are
 * global, so no lookup takes an organization.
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
}
