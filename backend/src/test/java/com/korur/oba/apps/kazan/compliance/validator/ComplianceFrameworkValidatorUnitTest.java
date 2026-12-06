package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceFrameworkRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class ComplianceFrameworkValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID controlId = UUID.randomUUID();
    private final UUID requirementId = UUID.randomUUID();
    private final ComplianceFramework framework = ComplianceFramework.builder().id(UUID.randomUUID())
            .key("ISO27001:2022").build();

    @Mock
    private ComplianceFrameworkRepository frameworkRepository;

    @Mock
    private ComplianceRequirementRepository requirementRepository;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private ComplianceFrameworkValidator validator;

    @Nested
    class EnsureFrameworkExists {

        @Test
        void knownKey_isStrippedAndReturnsTheFramework() {
            when(frameworkRepository.findByKeyIgnoreCase("iso27001:2022")).thenReturn(Optional.of(framework));

            assertThat(validator.ensureFrameworkExists("  iso27001:2022 ")).isSameAs(framework);
        }

        @Test
        void unknownKey_throwsNotFound() {
            when(frameworkRepository.findByKeyIgnoreCase("NIS2")).thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureFrameworkExists("NIS2"))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_COMPLIANCE_FRAMEWORK_FOUND.getCode());
        }
    }

    @Nested
    class EnsureRequirementExists {

        @Test
        void knownId_returnsTheRequirement() {
            ComplianceRequirement requirement = ComplianceRequirement.builder().id(requirementId).build();
            when(requirementRepository.findById(requirementId)).thenReturn(Optional.of(requirement));

            assertThat(validator.ensureRequirementExists(requirementId)).isSameAs(requirement);
        }

        @Test
        void unknownId_throwsNotFound() {
            when(requirementRepository.findById(requirementId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureRequirementExists(requirementId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_COMPLIANCE_REQUIREMENT_FOUND.getCode());
        }
    }

    @Nested
    class ValidateJustification {

        @Test
        void applicableWithoutJustification_passes() {
            assertThatCode(() -> validator.validateJustification(true, null, requirementId, organizationId))
                    .doesNotThrowAnyException();
        }

        @Test
        void notApplicableWithJustification_passes() {
            assertThatCode(() -> validator.validateJustification(false, "No premises", requirementId, organizationId))
                    .doesNotThrowAnyException();
        }

        @Test
        void notApplicableWithoutJustification_throwsValidation() {
            assertThatThrownBy(() -> validator.validateJustification(false, null, requirementId, organizationId))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_COMPLIANCE_JUSTIFICATION_REQUIRED.getCode());
        }
    }

    @Nested
    class EnsureRequirementsInFramework {

        @Test
        void noIds_returnsEmptyWithoutAQuery() {
            assertThat(validator.ensureRequirementsInFramework(framework, Set.of(), controlId, organizationId)).isEmpty();

            verify(requirementRepository, never()).findByFramework_IdAndIdInOrderBySortOrderAsc(any(), anyCollection());
        }

        @Test
        void everyIdInTheFramework_returnsTheRequirements() {
            ComplianceRequirement requirement = ComplianceRequirement.builder().id(requirementId).build();
            Set<UUID> ids = Set.of(requirementId);
            when(requirementRepository.findByFramework_IdAndIdInOrderBySortOrderAsc(framework.getId(), ids))
                    .thenReturn(List.of(requirement));

            assertThat(validator.ensureRequirementsInFramework(framework, ids, controlId, organizationId))
                    .containsExactly(requirement);
        }

        @Test
        void anIdOutsideTheFramework_throwsValidationNamingIt() {
            UUID outside = UUID.randomUUID();
            Set<UUID> ids = new LinkedHashSet<>(List.of(requirementId, outside));
            when(requirementRepository.findByFramework_IdAndIdInOrderBySortOrderAsc(framework.getId(), ids))
                    .thenReturn(List.of(ComplianceRequirement.builder().id(requirementId).build()));

            assertThatThrownBy(() -> validator.ensureRequirementsInFramework(framework, ids, controlId, organizationId))
                    .isInstanceOf(ValidationException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainKazanError.VAL_COMPLIANCE_REQUIREMENT_NOT_IN_FRAMEWORK.getCode())
                    .extracting("errorValues.requirementIds").isEqualTo(List.of(outside));
        }
    }
}
