package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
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

    /**
     * Purpose:
     * Checks that a save writes the decision with the stripped justification through the one
     * upsert and returns the recomputed requirement row.
     *
     * Bigger picture:
     * One statement inserts the first decision or updates the existing one, so two saves
     * at once cannot collide; surrounding spaces never reach the record.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void save_upsertsTheStrippedTextAndReturnsTheRow() {
        ComplianceRequirementDetailResponse row = mock(ComplianceRequirementDetailResponse.class);
        when(requirementRepository.findById(requirementId)).thenReturn(Optional.of(requirement));
        when(applicabilityRepository.upsert(organizationId, requirementId, false, "No premises", userId)).thenReturn(1);
        when(requirementQueryService.toDetail(organizationId, requirement)).thenReturn(row);

        ComplianceRequirementDetailResponse response = service.setApplicability(user, organizationId, requirementId,
                new ComplianceApplicabilityUpdateRequest(false, "  No premises  "));

        assertThat(response).isSameAs(row);
        verify(applicabilityRepository).upsert(organizationId, requirementId, false, "No premises", userId);
        verifyNoMoreInteractions(applicabilityRepository);
    }

    /**
     * Purpose:
     * Checks that an applicable save with a blank justification upserts null, so the stored
     * reason for inclusion is cleared.
     *
     * Bigger picture:
     * Changing a decision keeps one row per requirement; a blank reason is no reason.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void applicableWithBlankJustification_upsertsNull() {
        when(requirementRepository.findById(requirementId)).thenReturn(Optional.of(requirement));
        when(applicabilityRepository.upsert(organizationId, requirementId, true, null, userId)).thenReturn(1);

        service.setApplicability(user, organizationId, requirementId, new ComplianceApplicabilityUpdateRequest(true, "   "));

        verify(applicabilityRepository).upsert(organizationId, requirementId, true, null, userId);
        verifyNoMoreInteractions(applicabilityRepository);
    }

    /**
     * Purpose:
     * Checks that setting a requirement as not applicable without a justification fails
     * with KAZ_VAL_067 and writes nothing.
     *
     * Bigger picture:
     * ISO/IEC 27001 asks for a justification of every exclusion in the Statement of Applicability.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void notApplicableWithoutJustification_throwsAndWritesNothing() {
        when(requirementRepository.findById(requirementId)).thenReturn(Optional.of(requirement));

        assertThatThrownBy(() -> service.setApplicability(user, organizationId, requirementId,
                new ComplianceApplicabilityUpdateRequest(false, null)))
                .isInstanceOf(ValidationException.class)
                .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.VAL_COMPLIANCE_JUSTIFICATION_REQUIRED.getCode());

        verify(applicabilityRepository, never()).upsert(any(), any(), anyBoolean(), any(), any());
    }

    /**
     * Purpose:
     * Checks that an unknown requirement fails with not found and writes nothing.
     *
     * Bigger picture:
     * No applicability row may exist for a requirement that the seed data does not hold.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void unknownRequirement_throwsNotFoundAndWritesNothing() {
        when(requirementRepository.findById(requirementId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.setApplicability(user, organizationId, requirementId,
                new ComplianceApplicabilityUpdateRequest(true, null)))
                .isInstanceOf(NotFoundException.class);

        verify(applicabilityRepository, never()).upsert(any(), any(), anyBoolean(), any(), any());
    }
}
