package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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

/**
 * Purpose:
 * Pins the checks of {@link ComplianceFrameworkValidator}: framework and requirement
 * lookups, the justification rule, and that linked requirement IDs name existing requirements.
 *
 * Bigger picture:
 * The validator holds the business rules of compliance frameworks. Its error codes
 * reach the web and CLI clients, so each rule is pinned with the code it raises.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceFrameworkValidatorUnitTest {

    // The organization named in validation errors.
    private final UUID organizationId = UUID.randomUUID();

    // The control named in link validation errors.
    private final UUID controlId = UUID.randomUUID();

    // A requirement that exists in the framework.
    private final UUID requirementId = UUID.randomUUID();

    // The framework every lookup and link check uses.
    private final ComplianceFramework framework = ComplianceFramework.builder().id(UUID.randomUUID())
            .key("ISO27001:2022").build();

    // Resolves frameworks by key.
    @Mock
    private ComplianceFrameworkRepository frameworkRepository;

    // Resolves requirements by id.
    @Mock
    private ComplianceRequirementRepository requirementRepository;

    // Absorbs the validator logs.
    @Mock
    private LoggingService loggingService;

    // The validator under test, with its repositories mocked.
    @InjectMocks
    private ComplianceFrameworkValidator validator;

    /**
     * Purpose:
     * Groups the cases of resolving a framework by key.
     *
     * Bigger picture:
     * Clients name frameworks by key, so the lookup decides which framework a request acts on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    @DisplayName("Finding a framework by its key")
    class EnsureFrameworkExists {

        /**
         * Purpose:
         * Checks that a known key is stripped before the case-insensitive lookup and returns the framework.
         *
         * Bigger picture:
         * Keys typed in the CLI often carry spaces or another case.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("A known framework key, typed with spaces or another case, finds the framework")
        void knownKey_isStrippedAndReturnsTheFramework() {
            // Arrange
            // The framework is found under its key in lower case.
            when(frameworkRepository.findByKeyIgnoreCase("iso27001:2022")).thenReturn(Optional.of(framework));

            // Act: a member types the key with surrounding spaces.
            ComplianceFramework foundFramework = validator.ensureFrameworkExists("  iso27001:2022 ");

            // Assert: the spaces were stripped and the seeded framework came back.
            assertThat(foundFramework).isSameAs(framework);
        }

        /**
         * Purpose:
         * Checks that an unknown key fails with KAZ_NOT_025.
         *
         * Bigger picture:
         * A framework that is not seeded yet, such as NIS2, must be refused clearly.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("A framework key that is not seeded, such as NIS2, is refused with the framework-not-found code")
        void unknownKey_throwsNotFound() {
            // Arrange
            // No framework is seeded under the key NIS2.
            when(frameworkRepository.findByKeyIgnoreCase("NIS2")).thenReturn(Optional.empty());

            // Act and Assert: naming NIS2 is refused as a framework that was not found.
            assertThatThrownBy(() -> validator.ensureFrameworkExists("NIS2"))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_COMPLIANCE_FRAMEWORK_FOUND.getCode());
        }
    }

    /**
     * Purpose:
     * Groups the cases of resolving a requirement by id.
     *
     * Bigger picture:
     * Applicability is set per requirement id.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    @DisplayName("Finding a requirement by its id")
    class EnsureRequirementExists {

        /**
         * Purpose:
         * Checks that a known id returns the requirement.
         *
         * Bigger picture:
         * The service acts on the requirement the validator returns.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("A known requirement id finds the requirement")
        void knownId_returnsTheRequirement() {
            // Arrange
            // The requirement exists under its id.
            ComplianceRequirement requirement = ComplianceRequirement.builder().id(requirementId).build();
            when(requirementRepository.findById(requirementId)).thenReturn(Optional.of(requirement));

            // Act: a member decides on the requirement by its id.
            ComplianceRequirement foundRequirement = validator.ensureRequirementExists(requirementId);

            // Assert: the stored requirement came back.
            assertThat(foundRequirement).isSameAs(requirement);
        }

        /**
         * Purpose:
         * Checks that an unknown id fails with KAZ_NOT_024.
         *
         * Bigger picture:
         * No decision may be recorded for a requirement that does not exist.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("A requirement id that names nothing is refused with the requirement-not-found code")
        void unknownId_throwsNotFound() {
            // Arrange
            // No requirement exists under the id.
            when(requirementRepository.findById(requirementId)).thenReturn(Optional.empty());

            // Act and Assert: deciding on that id is refused as a requirement that was not found.
            assertThatThrownBy(() -> validator.ensureRequirementExists(requirementId))
                    .isInstanceOf(NotFoundException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.NOT_COMPLIANCE_REQUIREMENT_FOUND.getCode());
        }
    }

    /**
     * Purpose:
     * Groups the cases of the justification rule.
     *
     * Bigger picture:
     * ISO/IEC 27001 asks for a justification of every exclusion in the Statement of Applicability.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    @DisplayName("Requiring a justification for an exclusion")
    class ValidateJustification {

        /**
         * Purpose:
         * Checks that an applicable requirement needs no justification.
         *
         * Bigger picture:
         * Inclusion is the default and stays cheap to record.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("An applicable requirement needs no justification")
        void applicableWithoutJustification_passes() {
            // Arrange: an applicable requirement with no justification needs no setup.

            // Act and Assert: recording it as applicable raises no error.
            assertThatCode(() -> validator.validateJustification(true, null, requirementId, organizationId))
                    .doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that a not applicable requirement with a justification passes.
         *
         * Bigger picture:
         * This is the valid form of an exclusion.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("An excluded requirement with a justification is accepted")
        void notApplicableWithJustification_passes() {
            // Arrange: an exclusion that states its reason needs no setup.

            // Act and Assert: recording it raises no error.
            assertThatCode(() -> validator.validateJustification(false, "No premises", requirementId, organizationId))
                    .doesNotThrowAnyException();
        }

        /**
         * Purpose:
         * Checks that a not applicable requirement without a justification fails with KAZ_VAL_067.
         *
         * Bigger picture:
         * An unexplained exclusion would not survive an audit.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("An excluded requirement without a justification is refused with the justification-required code")
        void notApplicableWithoutJustification_throwsValidation() {
            // Arrange: an exclusion with no stated reason needs no setup.

            // Act and Assert: recording it is refused, because an unexplained exclusion would not survive an audit.
            assertThatThrownBy(() -> validator.validateJustification(false, null, requirementId, organizationId))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode")
                    .isEqualTo(ExceptionDomainKazanError.VAL_COMPLIANCE_JUSTIFICATION_REQUIRED.getCode());
        }
    }

    /**
     * Purpose:
     * Groups the cases of checking that linked requirement IDs name existing requirements.
     *
     * Bigger picture:
     * A control update carries the control's full set of requirement IDs over every framework,
     * so an ID of any framework passes and an ID of no requirement is refused.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Nested
    @DisplayName("Linking requirements to a control")
    class EnsureRequirementsExist {

        /**
         * Purpose:
         * Checks that an empty id set returns empty without a query.
         *
         * Bigger picture:
         * Unlinking every requirement of a control needs no lookup.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("Unlinking every requirement of a control needs no requirement lookup")
        void noIds_returnsEmptyWithoutAQuery() {
            // Arrange: a control update that links no requirement needs no setup.

            // Act: the member unlinks every requirement of the control.
            List<ComplianceRequirement> linkedRequirements = validator.ensureRequirementsExist(Set.of(), controlId, organizationId);

            // Assert: no requirement is linked and none was looked up.
            assertThat(linkedRequirements).isEmpty();
            verify(requirementRepository, never()).findAllById(anyCollection());
        }

        /**
         * Purpose:
         * Checks that ids that all name requirements, of different frameworks, return those requirements.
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
        @DisplayName("Ids that all name requirements link those requirements, whatever their framework")
        void everyIdNamesARequirement_returnsTheRequirementsOfEveryFramework() {
            // Arrange
            // Two existing requirements, each of a different framework.
            ComplianceRequirement requirement = ComplianceRequirement.builder().id(requirementId)
                    .frameworkId(framework.getId()).build();
            ComplianceRequirement ofAnotherFramework = ComplianceRequirement.builder().id(UUID.randomUUID())
                    .frameworkId(UUID.randomUUID()).build();
            Set<UUID> ids = new LinkedHashSet<>(List.of(requirementId, ofAnotherFramework.getId()));
            when(requirementRepository.findAllById(ids)).thenReturn(List.of(requirement, ofAnotherFramework));

            // Act: the member links both requirements to a control.
            List<ComplianceRequirement> linkedRequirements = validator.ensureRequirementsExist(ids, controlId, organizationId);

            // Assert: both requirements come back, in the order given.
            assertThat(linkedRequirements).containsExactly(requirement, ofAnotherFramework);
        }

        /**
         * Purpose:
         * Checks that an id of no requirement fails with KAZ_VAL_068 and names only that id.
         *
         * Bigger picture:
         * The client can show which requirement was wrong instead of rejecting the whole list blindly.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-06
         */
        @Test
        @DisplayName("An id that names no requirement is refused, and the refusal names only that id")
        void anUnknownId_throwsValidationNamingIt() {
            // Arrange
            // One id names an existing requirement; the other names none.
            UUID outside = UUID.randomUUID();
            Set<UUID> ids = new LinkedHashSet<>(List.of(requirementId, outside));
            when(requirementRepository.findAllById(ids))
                    .thenReturn(List.of(ComplianceRequirement.builder().id(requirementId).build()));

            // Act and Assert: linking both is refused, and only the unknown id is named, so the client can show it.
            assertThatThrownBy(() -> validator.ensureRequirementsExist(ids, controlId, organizationId))
                    .isInstanceOf(ValidationException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainKazanError.VAL_COMPLIANCE_REQUIREMENT_NOT_FOUND.getCode())
                    .extracting("errorValues.requirementIds").isEqualTo(List.of(outside));
        }
    }
}
