package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceFrameworkConstant;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The risk rules: a lookup never leaks another organization's risk, an approval has
 * its date (not in the future) and approvers and a draft neither, an acceptance has a
 * justification, and linked vulnerabilities and requirements must exist where the
 * request says.
 */
@ExtendWith(MockitoExtension.class)
class ComplianceRiskValidatorUnitTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);

    private final UUID organizationId = UUID.randomUUID();
    private final UUID riskId = UUID.randomUUID();

    @Mock
    private ComplianceRiskRepository riskRepository;

    @Mock
    private ComplianceRequirementRepository requirementRepository;

    @Mock
    private VulnerabilityQueryService vulnerabilityQueryService;

    @Mock
    private LoggingService loggingService;

    private ComplianceRiskValidator validator;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-06T23:30:00Z"), ZoneOffset.UTC);
        validator = new ComplianceRiskValidator(riskRepository, requirementRepository, vulnerabilityQueryService,
                clock, loggingService);
    }

    private static void assertCode(Throwable exception, ExceptionDomainKazanError error) {
        assertThat(((ApplicationException) exception).getErrorCode()).isEqualTo(error.getCode());
    }

    @Nested
    class EnsureRiskExists {

        @Test
        void riskOfTheOrganization_returnsIt() {
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).build();
            when(riskRepository.findByIdAndOrganizationId(riskId, organizationId)).thenReturn(Optional.of(risk));

            assertThat(validator.ensureRiskExists(organizationId, riskId)).isSameAs(risk);
        }

        @Test
        void riskOfAnotherOrganization_throwsNotFound() {
            when(riskRepository.findByIdAndOrganizationId(riskId, organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureRiskExists(organizationId, riskId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertCode(exception, ExceptionDomainKazanError.NOT_COMPLIANCE_RISK_FOUND));
        }
    }

    @Nested
    class ValidateApproval {

        @Test
        void approvedTodayWithApprovers_passes() {
            assertThatCode(() -> validator.validateApproval(ComplianceRiskApproval.APPROVED, TODAY, "CISO"))
                    .doesNotThrowAnyException();
        }

        @Test
        void draftWithNeither_passes() {
            assertThatCode(() -> validator.validateApproval(ComplianceRiskApproval.DRAFT, null, null))
                    .doesNotThrowAnyException();
        }

        @Test
        void approvedTomorrow_throwsValidation() {
            assertThatThrownBy(() -> validator.validateApproval(ComplianceRiskApproval.APPROVED, TODAY.plusDays(1),
                    "CISO"))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_APPROVAL_INCONSISTENT);
                        assertThat(exception.getErrorValues()).isEqualTo(
                                Map.of(ComplianceRiskConstant.FIELD_APPROVAL, ComplianceRiskApproval.APPROVED));
                    });
        }

        @Test
        void approvedWithoutDateOrApprovers_throwsValidation() {
            assertThatThrownBy(() -> validator.validateApproval(ComplianceRiskApproval.APPROVED, null, "CISO"))
                    .isInstanceOf(ValidationException.class);
            assertThatThrownBy(() -> validator.validateApproval(ComplianceRiskApproval.APPROVED, TODAY, null))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void draftWithADateOrApprovers_throwsValidation() {
            assertThatThrownBy(() -> validator.validateApproval(ComplianceRiskApproval.DRAFT, TODAY, null))
                    .isInstanceOf(ValidationException.class);
            assertThatThrownBy(() -> validator.validateApproval(ComplianceRiskApproval.DRAFT, null, "CISO"))
                    .isInstanceOf(ValidationException.class);
        }
    }

    @Nested
    class ValidateAcceptance {

        @Test
        void acceptanceWithJustificationOrOtherTreatment_passes() {
            assertThatCode(() -> validator.validateAcceptance(ComplianceRiskTreatment.ACCEPTANCE, "Low impact"))
                    .doesNotThrowAnyException();
            assertThatCode(() -> validator.validateAcceptance(ComplianceRiskTreatment.REDUCTION, null))
                    .doesNotThrowAnyException();
        }

        @Test
        void acceptanceWithoutJustification_throwsValidation() {
            assertThatThrownBy(() -> validator.validateAcceptance(ComplianceRiskTreatment.ACCEPTANCE, null))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_ACCEPTANCE_JUSTIFICATION_REQUIRED));
        }
    }

    @Nested
    class EnsureVulnerabilitiesExist {

        @Test
        void noIds_returnsNone() {
            assertThat(validator.ensureVulnerabilitiesExist(organizationId, List.of())).isEmpty();
        }

        @Test
        void allLiveVulnerabilitiesOfTheOrganization_returnsThem() {
            UUID id = UUID.randomUUID();
            Vulnerability vulnerability = Vulnerability.builder().id(id).build();
            when(vulnerabilityQueryService.getEntitiesByIds(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(vulnerability));

            assertThat(validator.ensureVulnerabilitiesExist(organizationId, List.of(id, id)))
                    .containsExactly(vulnerability);
        }

        @Test
        void aMissingVulnerability_throwsValidationNamingIt() {
            UUID missing = UUID.randomUUID();
            when(vulnerabilityQueryService.getEntitiesByIds(eq(organizationId), anyCollection()))
                    .thenReturn(List.of());

            assertThatThrownBy(() -> validator.ensureVulnerabilitiesExist(organizationId, List.of(missing)))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_VULNERABILITY_NOT_FOUND);
                        assertThat(exception.getErrorValues()).isEqualTo(
                                Map.of(ComplianceRiskConstant.FIELD_VULNERABILITY_IDS, List.of(missing)));
                    });
        }
    }

    @Nested
    class EnsureRequirementsInFramework {

        private final ComplianceFramework framework = ComplianceFramework.builder().id(UUID.randomUUID())
                .key("ISO27001-2022").build();

        @Test
        void noIds_returnsNone() {
            assertThat(validator.ensureRequirementsInFramework(framework, List.of(), riskId, organizationId))
                    .isEmpty();
        }

        @Test
        void requirementsOfTheFramework_returnsThem() {
            UUID id = UUID.randomUUID();
            ComplianceRequirement requirement = ComplianceRequirement.builder().id(id).build();
            when(requirementRepository.findByFramework_IdAndIdInOrderBySortOrderAsc(eq(framework.getId()),
                    anyCollection())).thenReturn(List.of(requirement));

            assertThat(validator.ensureRequirementsInFramework(framework, List.of(id), riskId, organizationId))
                    .containsExactly(requirement);
        }

        @Test
        void aRequirementOfAnotherFramework_throwsValidationNamingIt() {
            UUID foreign = UUID.randomUUID();
            when(requirementRepository.findByFramework_IdAndIdInOrderBySortOrderAsc(eq(framework.getId()),
                    anyCollection())).thenReturn(List.of());

            assertThatThrownBy(() -> validator.ensureRequirementsInFramework(framework, List.of(foreign), riskId,
                    organizationId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_REQUIREMENT_NOT_IN_FRAMEWORK);
                        assertThat(exception.getErrorValues()).isEqualTo(Map.of(
                                ComplianceFrameworkConstant.FIELD_FRAMEWORK_KEY_VALUE, "ISO27001-2022",
                                ComplianceFrameworkConstant.FIELD_REQUIREMENT_IDS, List.of(foreign)));
                    });
        }
    }
}
