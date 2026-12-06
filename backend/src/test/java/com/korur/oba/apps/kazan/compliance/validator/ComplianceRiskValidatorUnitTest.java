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
import static org.mockito.Mockito.verifyNoInteractions;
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
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the risk rules: a lookup never leaks another organization's risk, an approval has its date (not in the future)
 * and approvers and a draft neither, an acceptance has a justification, and linked vulnerabilities and requirements
 * exist where the request says.
 *
 * Bigger picture:
 * The risk register is what an organization presents for ISO/IEC 27001 risk assessment and treatment; the validator
 * keeps these rules in one place, so the risk services only orchestrate.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceRiskValidatorUnitTest {

    // The day of the fixed clock in UTC, the latest valid approval date.
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 6);

    // The organization the request acts in.
    private final UUID organizationId = UUID.randomUUID();

    // The risk every lookup asks for.
    private final UUID riskId = UUID.randomUUID();

    // Answers the risk lookups, scoped to the organization.
    @Mock
    private ComplianceRiskRepository riskRepository;

    // Answers which requirements belong to a framework.
    @Mock
    private ComplianceRequirementRepository requirementRepository;

    // Answers which live vulnerabilities of the organization exist.
    @Mock
    private VulnerabilityQueryService vulnerabilityQueryService;

    // Takes the refusal logs, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The validator under test, built in setUp with a fixed clock.
    private ComplianceRiskValidator validator;

    /**
     * Purpose:
     * Builds the validator with a clock fixed late on 2026-12-06 in UTC.
     *
     * Bigger picture:
     * The approval date may not lie in the future, so a fixed clock makes today and tomorrow exact.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-06T23:30:00Z"), ZoneOffset.UTC);
        validator = new ComplianceRiskValidator(riskRepository, requirementRepository, vulnerabilityQueryService,
                clock, loggingService);
    }

    /**
     * Purpose:
     * Checks that the exception carries the expected Kazan error code.
     *
     * Bigger picture:
     * Clients map the error code to their message, so each refusal must answer the code the API documents.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param exception the exception the validator threw
     * @param error the error whose code is expected
     */
    private static void assertCode(Throwable exception, ExceptionDomainKazanError error) {
        assertThat(((ApplicationException) exception).getErrorCode()).isEqualTo(error.getCode());
    }

    /**
     * Purpose:
     * Groups the single risk lookup by ID within the organization.
     *
     * Bigger picture:
     * Every risk endpoint starts with this lookup, so it decides whether another organization's risk can leak.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class EnsureRiskExists {

        /**
         * Purpose:
         * Checks that a risk of the organization is returned as stored.
         *
         * Bigger picture:
         * Callers work on the entity the lookup returns, so it must be the stored one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void riskOfTheOrganization_returnsIt() {
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).build();
            when(riskRepository.findByIdAndOrganizationId(riskId, organizationId)).thenReturn(Optional.of(risk));

            assertThat(validator.ensureRiskExists(organizationId, riskId)).isSameAs(risk);
        }

        /**
         * Purpose:
         * Checks that a risk the organization does not own answers not found (KAZ_NOT_026).
         *
         * Bigger picture:
         * Answering not found instead of forbidden keeps another organization's risks invisible.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void riskOfAnotherOrganization_throwsNotFound() {
            when(riskRepository.findByIdAndOrganizationId(riskId, organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureRiskExists(organizationId, riskId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertCode(exception, ExceptionDomainKazanError.NOT_COMPLIANCE_RISK_FOUND));
        }
    }

    /**
     * Purpose:
     * Groups the rule that an approved risk has an approval date, not in the future, and approvers, and a draft has
     * neither.
     *
     * Bigger picture:
     * Risk owners approve the treatment plan and residual risks, so the register must show who approved it and when.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class ValidateApproval {

        /**
         * Purpose:
         * Checks that an approval dated today with approvers passes.
         *
         * Bigger picture:
         * Today is the latest valid approval date.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void approvedTodayWithApprovers_passes() {
            assertThatCode(() -> validator.validateApproval(ComplianceRiskApproval.APPROVED, TODAY, "CISO"))
                    .doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that a draft without date and approvers passes.
         *
         * Bigger picture:
         * A draft is not approved yet, so it carries no approval data.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void draftWithNeither_passes() {
            assertThatCode(() -> validator.validateApproval(ComplianceRiskApproval.DRAFT, null, null))
                    .doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that an approval dated tomorrow fails with KAZ_VAL_069 naming the approval value.
         *
         * Bigger picture:
         * An approval cannot be recorded before it happened.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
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

        /**
         * Purpose:
         * Checks that an approval without a date, or without approvers, fails validation.
         *
         * Bigger picture:
         * An approval is only traceable with both who and when.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void approvedWithoutDateOrApprovers_throwsValidation() {
            assertThatThrownBy(() -> validator.validateApproval(ComplianceRiskApproval.APPROVED, null, "CISO"))
                    .isInstanceOf(ValidationException.class);
            assertThatThrownBy(() -> validator.validateApproval(ComplianceRiskApproval.APPROVED, TODAY, null))
                    .isInstanceOf(ValidationException.class);
        }

        /**
         * Purpose:
         * Checks that a draft with a date, or with approvers, fails validation.
         *
         * Bigger picture:
         * Approval data on a draft would suggest an approval that never happened.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void draftWithADateOrApprovers_throwsValidation() {
            assertThatThrownBy(() -> validator.validateApproval(ComplianceRiskApproval.DRAFT, TODAY, null))
                    .isInstanceOf(ValidationException.class);
            assertThatThrownBy(() -> validator.validateApproval(ComplianceRiskApproval.DRAFT, null, "CISO"))
                    .isInstanceOf(ValidationException.class);
        }
    }

    /**
     * Purpose:
     * Groups the rule that accepting a risk needs a justification.
     *
     * Bigger picture:
     * Accepting a risk instead of treating it is a decision an auditor asks to see justified.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class ValidateAcceptance {

        /**
         * Purpose:
         * Checks that an acceptance with a justification passes, and another treatment without one.
         *
         * Bigger picture:
         * Only acceptance needs the justification.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void acceptanceWithJustificationOrOtherTreatment_passes() {
            assertThatCode(() -> validator.validateAcceptance(ComplianceRiskTreatment.ACCEPTANCE, "Low impact"))
                    .doesNotThrowAnyException();
            assertThatCode(() -> validator.validateAcceptance(ComplianceRiskTreatment.REDUCTION, null))
                    .doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that an acceptance without a justification fails with KAZ_VAL_070.
         *
         * Bigger picture:
         * The register must never hold an accepted risk without its reason.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void acceptanceWithoutJustification_throwsValidation() {
            assertThatThrownBy(() -> validator.validateAcceptance(ComplianceRiskTreatment.ACCEPTANCE, null))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_ACCEPTANCE_JUSTIFICATION_REQUIRED));
        }
    }

    /**
     * Purpose:
     * Groups the check of the vulnerability IDs a risk is linked to.
     *
     * Bigger picture:
     * The link table has no organization column, so this check keeps a risk from citing another organization's or a
     * deleted vulnerability.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class EnsureVulnerabilitiesExist {

        /**
         * Purpose:
         * Checks that an empty list returns no vulnerabilities.
         *
         * Bigger picture:
         * An empty list clears the links, so it is valid.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void noIds_returnsNone() {
            assertThat(validator.ensureVulnerabilitiesExist(organizationId, List.of())).isEmpty();
        }

        /**
         * Purpose:
         * Checks that a list naming a live vulnerability of the organization twice returns it once.
         *
         * Bigger picture:
         * A repeated ID in a request is harmless, so it must not count as a missing vulnerability.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void allLiveVulnerabilitiesOfTheOrganization_returnsThem() {
            UUID id = UUID.randomUUID();
            Vulnerability vulnerability = Vulnerability.builder().id(id).build();
            when(vulnerabilityQueryService.getEntitiesByIds(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(vulnerability));

            assertThat(validator.ensureVulnerabilitiesExist(organizationId, List.of(id, id)))
                    .containsExactly(vulnerability);
        }

        /**
         * Purpose:
         * Checks that a vulnerability that is missing, foreign or deleted fails with KAZ_VAL_071 and names it in the
         * error values.
         *
         * Bigger picture:
         * The client can point the user at the one wrong vulnerability.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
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

    /**
     * Purpose:
     * Groups the check that the requirement IDs a risk is linked to belong to the given framework.
     *
     * Bigger picture:
     * A risk is linked to the requirements of one framework at a time, so a requirement of another framework would mix
     * frameworks.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class EnsureRequirementsInFramework {

        // The framework the requirements must belong to.
        private final ComplianceFramework framework = ComplianceFramework.builder().id(UUID.randomUUID())
                .key("ISO27001-2022").build();

        /**
         * Purpose:
         * Checks that an empty list returns no requirements.
         *
         * Bigger picture:
         * An empty list clears the links of the framework, so it is valid.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void noIds_returnsNone() {
            assertThat(validator.ensureRequirementsInFramework(framework, List.of(), riskId, organizationId))
                    .isEmpty();
        }

        /**
         * Purpose:
         * Checks that requirements of the framework are returned.
         *
         * Bigger picture:
         * The service links exactly the requirements the validator returns.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void requirementsOfTheFramework_returnsThem() {
            UUID id = UUID.randomUUID();
            ComplianceRequirement requirement = ComplianceRequirement.builder().id(id).build();
            when(requirementRepository.findByFramework_IdAndIdInOrderByCodeAsc(eq(framework.getId()),
                    anyCollection())).thenReturn(List.of(requirement));

            assertThat(validator.ensureRequirementsInFramework(framework, List.of(id), riskId, organizationId))
                    .containsExactly(requirement);
        }

        /**
         * Purpose:
         * Checks that a requirement outside the framework fails with KAZ_VAL_068 naming the framework key and the ID.
         *
         * Bigger picture:
         * The client can tell the user which requirement does not belong to the chosen framework.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void aRequirementOfAnotherFramework_throwsValidationNamingIt() {
            UUID foreign = UUID.randomUUID();
            when(requirementRepository.findByFramework_IdAndIdInOrderByCodeAsc(eq(framework.getId()),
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

    /**
     * Purpose:
     * Groups the checks of the version a client write of a risk is based on.
     *
     * Bigger picture:
     * The version check keeps two admins from overwriting each other's edit of the same risk unseen.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    class EnsureVersion {

        // The ID of the risk the cases check.
        private final UUID riskId = UUID.randomUUID();

        /**
         * Purpose:
         * Checks that the stored version passes and nothing is logged.
         *
         * Bigger picture:
         * A client that read the risk as it is now may write it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void storedVersion_passes() {
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).version(3L).build();

            assertThatCode(() -> validator.ensureVersion(organizationId, risk, 3L)).doesNotThrowAnyException();
            verifyNoInteractions(loggingService);
        }

        /**
         * Purpose:
         * Checks that an older version is refused with KAZ_STA_033, the risk ID and the stored version.
         *
         * Bigger picture:
         * Someone saved the risk after the client read it, so the client must reload first.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void olderVersion_throwsConflictWithTheStoredVersion() {
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).version(3L).build();

            assertThatThrownBy(() -> validator.ensureVersion(organizationId, risk, 2L))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertThat(exception.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_RISK_VERSION_OUTDATED.getCode());
                        assertThat(exception.getErrorValues())
                                .containsEntry("version", 3L)
                                .containsEntry("riskId", riskId.toString());
                    });
        }

        /**
         * Purpose:
         * Checks that a version newer than the stored one is refused too.
         *
         * Bigger picture:
         * No client can have read a version that was never stored, so it is not trusted either.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        void newerVersion_throwsConflict() {
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).version(3L).build();

            assertThatThrownBy(() -> validator.ensureVersion(organizationId, risk, 4L))
                    .isInstanceOf(ConflictException.class);
        }
    }
}
