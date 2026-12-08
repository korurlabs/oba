package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceApplicabilityUpdateRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementDetailResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceApplicabilityRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceFrameworkRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRequirementRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRequirementQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins how {@link ComplianceApplicabilityServiceImpl} records whether a requirement
 * applies to the organization.
 *
 * Bigger picture:
 * The applicability decision and its justification are the core of a Statement of
 * Applicability. Every save is one upsert, so the first save inserts the row and a
 * later one updates it without a collision, and a requirement set as not applicable
 * always carries a justification.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceApplicabilityServiceImplUnitTest {

    // The organization that records the decision.
    private final UUID organizationId = UUID.randomUUID();

    // The requirement the decision is about.
    private final UUID requirementId = UUID.randomUUID();

    // The admin who decides, recorded as creator and updater.
    private final UUID userId = UUID.randomUUID();

    // Inserts or updates the organization's applicability row in one statement.
    @Mock
    private ComplianceApplicabilityRepository applicabilityRepository;

    // Looked up by the real validator to resolve the requirement.
    @Mock
    private ComplianceRequirementRepository requirementRepository;

    // Needed by the real validator; unused by these cases.
    @Mock
    private ComplianceFrameworkRepository frameworkRepository;

    // Builds the requirement row the service returns.
    @Mock
    private ComplianceRequirementQueryService requirementQueryService;

    // Absorbs the service and validator logs.
    @Mock
    private LoggingService loggingService;

    // Built by hand so the real validator can be passed in.
    private ComplianceApplicabilityServiceImpl service;

    // The deciding admin as an entity.
    private User user;

    // The requirement the repository returns.
    private ComplianceRequirement requirement;

    /**
     * Purpose:
     * Builds the service with the real validator over mocked repositories, and the user and requirement.
     *
     * Bigger picture:
     * Running the real validator keeps the error codes in these tests the ones clients receive.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        // The real validator runs over the mocked repositories, so the error codes are the production ones.
        ComplianceFrameworkValidator validator = new ComplianceFrameworkValidator(frameworkRepository,
                requirementRepository, loggingService);
        service = new ComplianceApplicabilityServiceImpl(applicabilityRepository, requirementQueryService, validator,
                loggingService);
        user = User.builder().id(userId).build();
        requirement = ComplianceRequirement.builder().id(requirementId).build();
    }

    @Nested
    @DisplayName("Recording whether a requirement applies to the organization")
    class SetApplicability {

        @Test
        @DisplayName("A decision is saved in one upsert with its justification stripped of surrounding spaces, and the recomputed requirement is returned")
        void decisionWithPaddedJustification_isSavedStrippedAndTheRequirementIsReturned() {
            // Arrange
            // The requirement exists and its recomputed detail row is ready to return.
            ComplianceRequirementDetailResponse recomputedRow = mock(ComplianceRequirementDetailResponse.class);
            when(requirementRepository.findById(requirementId)).thenReturn(Optional.of(requirement));
            when(applicabilityRepository.upsert(organizationId, requirementId, false, "No premises", userId)).thenReturn(1);
            when(requirementQueryService.toDetail(organizationId, requirement)).thenReturn(recomputedRow);

            // Act: the admin marks the requirement not applicable, with spaces around the justification.
            ComplianceRequirementDetailResponse updatedRequirement = service.setApplicability(user, organizationId,
                    requirementId, new ComplianceApplicabilityUpdateRequest(false, "  No premises  "));

            // Assert: the stripped text was written in the single upsert and the recomputed row came back.
            assertThat(updatedRequirement).isSameAs(recomputedRow);
            verify(applicabilityRepository).upsert(organizationId, requirementId, false, "No premises", userId);
            verifyNoMoreInteractions(applicabilityRepository);
        }

        @Test
        @DisplayName("An applicable requirement with a blank justification clears the stored reason for inclusion")
        void applicableWithBlankJustification_clearsTheStoredReason() {
            // Arrange
            // The requirement exists.
            when(requirementRepository.findById(requirementId)).thenReturn(Optional.of(requirement));
            when(applicabilityRepository.upsert(organizationId, requirementId, true, null, userId)).thenReturn(1);

            // Act: the admin marks the requirement applicable with a blank justification.
            service.setApplicability(user, organizationId, requirementId,
                    new ComplianceApplicabilityUpdateRequest(true, "   "));

            // Assert: a null reason was written, in one upsert and nothing else.
            verify(applicabilityRepository).upsert(organizationId, requirementId, true, null, userId);
            verifyNoMoreInteractions(applicabilityRepository);
        }

        @Test
        @DisplayName("A requirement cannot be marked not applicable without a justification, and nothing is written")
        void notApplicableWithoutJustification_isRejectedAndNothingIsWritten() {
            // Arrange
            // The requirement exists.
            when(requirementRepository.findById(requirementId)).thenReturn(Optional.of(requirement));

            // Act: the admin marks the requirement not applicable with no justification.
            // Assert: the request is refused with the justification-required error, and no row was written.
            assertThatThrownBy(() -> service.setApplicability(user, organizationId, requirementId,
                    new ComplianceApplicabilityUpdateRequest(false, null)))
                    .isInstanceOf(ValidationException.class)
                    .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.VAL_COMPLIANCE_JUSTIFICATION_REQUIRED.getCode());
            verify(applicabilityRepository, never()).upsert(any(), any(), anyBoolean(), any(), any());
        }

        @Test
        @DisplayName("A requirement the seed data does not hold is reported as not found, and nothing is written")
        void unknownRequirement_isReportedNotFoundAndNothingIsWritten() {
            // Arrange
            // No requirement exists under the id.
            when(requirementRepository.findById(requirementId)).thenReturn(Optional.empty());

            // Act: the admin records a decision for the unknown requirement.
            // Assert: the request is refused as not found, and no row was written.
            assertThatThrownBy(() -> service.setApplicability(user, organizationId, requirementId,
                    new ComplianceApplicabilityUpdateRequest(true, null)))
                    .isInstanceOf(NotFoundException.class);
            verify(applicabilityRepository, never()).upsert(any(), any(), anyBoolean(), any(), any());
        }
    }
}
