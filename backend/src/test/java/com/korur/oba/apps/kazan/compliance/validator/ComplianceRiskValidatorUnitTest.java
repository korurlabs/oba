package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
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
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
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
 * @updated 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Risk rules of the compliance register")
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
        validator = new ComplianceRiskValidator(riskRepository, requirementRepository, clock, loggingService);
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
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Looking up one risk of the organization")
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A risk of the organization is returned as stored")
        void riskOfTheOrganization_isReturnedAsStored() {
            // Arrange: the organization owns the risk.
            ComplianceRisk storedRisk = ComplianceRisk.builder().id(riskId).build();
            when(riskRepository.findByIdAndOrganizationId(riskId, organizationId)).thenReturn(Optional.of(storedRisk));

            // Act: a risk endpoint looks the risk up.
            ComplianceRisk foundRisk = validator.ensureRiskExists(organizationId, riskId);

            // Assert: the stored risk comes back.
            assertThat(foundRisk).isSameAs(storedRisk);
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A risk the organization does not own reads as missing")
        void riskOfAnotherOrganization_readsAsMissing() {
            // Arrange: the organization has no risk with the ID.
            when(riskRepository.findByIdAndOrganizationId(riskId, organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the lookup answers not found with the risk code.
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
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Keeping the approval date and approvers in step with the approval")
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An approval dated today with approvers is accepted")
        void approvedTodayWithApprovers_isAccepted() {
            // Act and Assert: an approval on the latest valid day passes.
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A draft without an approval date and approvers is accepted")
        void draftWithNeither_isAccepted() {
            // Act and Assert: a draft without approval data passes.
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An approval dated tomorrow is refused naming the approval")
        void approvedTomorrow_isRefusedNamingTheApproval() {
            // Act and Assert: an approval dated in the future is refused with the approval code and field.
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An approval without a date, or without approvers, is refused")
        void approvedWithoutDateOrApprovers_isRefused() {
            // Act and Assert: an approval without a date is refused.
            assertThatThrownBy(() -> validator.validateApproval(ComplianceRiskApproval.APPROVED, null, "CISO"))
                    .isInstanceOf(ValidationException.class);

            // Act and Assert: an approval without approvers is refused.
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A draft with an approval date, or with approvers, is refused")
        void draftWithADateOrApprovers_isRefused() {
            // Act and Assert: a draft with an approval date is refused.
            assertThatThrownBy(() -> validator.validateApproval(ComplianceRiskApproval.DRAFT, TODAY, null))
                    .isInstanceOf(ValidationException.class);

            // Act and Assert: a draft with approvers is refused.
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
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Requiring a justification for an accepted risk")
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An acceptance with a justification, and another treatment without one, are accepted")
        void acceptanceWithJustificationOrOtherTreatment_isAccepted() {
            // Act and Assert: an acceptance with its justification passes.
            assertThatCode(() -> validator.validateAcceptance(ComplianceRiskTreatment.ACCEPTANCE, "Low impact"))
                    .doesNotThrowAnyException();

            // Act and Assert: a reduction needs no justification.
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An acceptance without a justification is refused")
        void acceptanceWithoutJustification_isRefused() {
            // Act and Assert: the check refuses with the justification code.
            assertThatThrownBy(() -> validator.validateAcceptance(ComplianceRiskTreatment.ACCEPTANCE, null))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_ACCEPTANCE_JUSTIFICATION_REQUIRED));
        }
    }

    /**
     * Purpose:
     * Groups the check that the requirement IDs a risk is linked to name requirements of the catalogue.
     *
     * Bigger picture:
     * A risk update carries the full requirement set of every framework, so each ID only has to name a requirement;
     * an unknown ID is refused so the client can fix its list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Checking the requirements a risk should link to")
    class EnsureRequirementsExist {

        /**
         * Purpose:
         * Checks that an empty list returns no requirements without a query.
         *
         * Bigger picture:
         * An empty list unlinks every requirement, so it is valid.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An empty list is accepted without asking the database")
        void noRequirements_areAcceptedWithoutAQuery() {
            // Act: a risk update unlinks every requirement.
            List<ComplianceRequirement> linkedRequirements =
                    validator.ensureRequirementsExist(List.of(), riskId, organizationId);

            // Assert: nothing comes back, and the requirements were not read.
            assertThat(linkedRequirements).isEmpty();
            verify(requirementRepository, never()).findAllById(anyCollection());
        }

        /**
         * Purpose:
         * Checks that known requirements are returned, a duplicate ID counting once.
         *
         * Bigger picture:
         * The service links exactly the requirements the validator returns.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("Known requirements are accepted, and one named twice counts once")
        void knownRequirements_areAcceptedAndCountedOnce() {
            // Arrange: the catalogue holds the requirement the request names twice.
            UUID requirementId = UUID.randomUUID();
            ComplianceRequirement storedRequirement = ComplianceRequirement.builder().id(requirementId).build();
            when(requirementRepository.findAllById(anyCollection())).thenReturn(List.of(storedRequirement));

            // Act: a risk update checks the requested requirements.
            List<ComplianceRequirement> linkedRequirements = validator.ensureRequirementsExist(
                    List.of(requirementId, requirementId), riskId, organizationId);

            // Assert: the requirement comes back once.
            assertThat(linkedRequirements).containsExactly(storedRequirement);
        }

        /**
         * Purpose:
         * Checks that an unknown requirement ID fails with KAZ_VAL_068 naming the ID under requirementIds.
         *
         * Bigger picture:
         * The client can tell the user which requirement in the list does not exist.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An unknown requirement is refused naming it under requirementIds")
        void unknownRequirement_isRefusedNamingIt() {
            // Arrange: the catalogue does not hold the requested requirement.
            UUID unknownRequirementId = UUID.randomUUID();
            when(requirementRepository.findAllById(anyCollection())).thenReturn(List.of());

            // Act and Assert: the check refuses with the requirement code and names the unknown ID.
            assertThatThrownBy(() -> validator.ensureRequirementsExist(List.of(unknownRequirementId), riskId,
                    organizationId))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_REQUIREMENT_NOT_FOUND);
                        assertThat(exception.getErrorValues()).isEqualTo(Map.of(
                                ComplianceRiskConstant.FIELD_REQUIREMENT_IDS, List.of(unknownRequirementId)));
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
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Refusing a risk edit based on an outdated version")
    class EnsureVersion {

        // The ID of the risk the cases check.
        private final UUID riskId = UUID.randomUUID();

        /**
         * Purpose:
         * Builds the risk the version cases edit, stored at version 3.
         *
         * Bigger picture:
         * Every version case compares the client's version with this stored one.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         * @return the stored risk
         */
        private ComplianceRisk aRiskAtVersion3() {
            return ComplianceRisk.builder().id(riskId).version(3L).build();
        }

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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An edit based on the stored version is accepted without a refusal log")
        void storedVersion_isAccepted() {
            // Arrange: the risk is stored at version 3.
            ComplianceRisk storedRisk = aRiskAtVersion3();

            // Act and Assert: an edit based on version 3 passes, and nothing is refused.
            assertThatCode(() -> validator.ensureVersion(organizationId, storedRisk, 3L)).doesNotThrowAnyException();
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An edit based on an older version is refused naming the risk and the stored version")
        void olderVersion_isRefusedWithTheStoredVersion() {
            // Arrange: the risk is stored at version 3.
            ComplianceRisk storedRisk = aRiskAtVersion3();

            // Act and Assert: an edit based on version 2 is refused with the stored version.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId, storedRisk, 2L))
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An edit based on a version that was never stored is refused")
        void newerVersion_isRefused() {
            // Arrange: the risk is stored at version 3.
            ComplianceRisk storedRisk = aRiskAtVersion3();

            // Act and Assert: an edit based on version 4 is refused.
            assertThatThrownBy(() -> validator.ensureVersion(organizationId, storedRisk, 4L))
                    .isInstanceOf(ConflictException.class);
        }
    }

    @Nested
    @DisplayName("Deleting a risk that drills test")
    class EnsureNotTestedByDrills {

        @Test
        @DisplayName("A risk no drill tests may be deleted")
        void riskWithoutDrills_passes() {
            // Arrange: a risk no drill names.
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).build();

            // Act and Assert: the delete may go on.
            assertThatCode(() -> validator.ensureNotTestedByDrills(risk, List.of())).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A risk drills test is refused with 409 naming the drills")
        void riskTestedByDrills_isRefusedNamingTheDrills() {
            // Arrange: two drills test the risk.
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).build();
            List<String> drillKeys = List.of("KDRL-01", "KDRL-03");

            // Act and Assert: the delete is refused with the drill keys in the error values.
            assertThatThrownBy(() -> validator.ensureNotTestedByDrills(risk, drillKeys))
                    .isInstanceOf(ConflictException.class)
                    .satisfies(exception -> {
                        ApplicationException conflict = (ApplicationException) exception;
                        assertThat(conflict.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_COMPLIANCE_RISK_HAS_DRILLS.getCode());
                        assertThat(conflict.getErrorValues()).containsEntry("drillKeys", drillKeys);
                    });
        }
    }
}
