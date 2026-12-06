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
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceApplicabilityRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceApplicability;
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

@ExtendWith(MockitoExtension.class)
class ComplianceApplicabilityServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID requirementId = UUID.randomUUID();
    private final UUID userId = UUID.randomUUID();

    @Mock
    private ComplianceApplicabilityRepository applicabilityRepository;

    @Mock
    private ComplianceRequirementRepository requirementRepository;

    @Mock
    private ComplianceFrameworkRepository frameworkRepository;

    @Mock
    private ComplianceRequirementQueryService requirementQueryService;

    @Mock
    private LoggingService loggingService;

    private ComplianceApplicabilityServiceImpl service;
    private User user;
    private ComplianceRequirement requirement;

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

    @Test
    void firstSave_insertsTheStrippedTextAndReturnsTheRow() {
        ComplianceRequirementResponse row = mock(ComplianceRequirementResponse.class);
        when(requirementRepository.findById(requirementId)).thenReturn(Optional.of(requirement));
        when(applicabilityRepository.insertIfAbsent(organizationId, requirementId, false, "No premises", userId))
                .thenReturn(1);
        when(requirementQueryService.toRow(organizationId, requirement)).thenReturn(row);

        ComplianceRequirementResponse response = service.setApplicability(user, organizationId, requirementId,
                new ComplianceApplicabilityRequest(false, "  No premises  "));

        assertThat(response).isSameAs(row);
        verify(applicabilityRepository, never()).findForUpdate(any(), any());
    }

    @Test
    void laterSave_locksAndUpdatesTheRowWithABlankJustificationAsNull() {
        ComplianceApplicability existing = ComplianceApplicability.builder().organizationId(organizationId)
                .requirement(requirement).applicable(false).justification("No premises").build();
        when(requirementRepository.findById(requirementId)).thenReturn(Optional.of(requirement));
        when(applicabilityRepository.insertIfAbsent(organizationId, requirementId, true, null, userId)).thenReturn(0);
        when(applicabilityRepository.findForUpdate(organizationId, requirementId)).thenReturn(Optional.of(existing));

        service.setApplicability(user, organizationId, requirementId, new ComplianceApplicabilityRequest(true, "   "));

        assertThat(existing.isApplicable()).isTrue();
        assertThat(existing.getJustification()).isNull();
        assertThat(existing.getUpdatedBy()).isSameAs(user);
        verify(applicabilityRepository).saveAndFlush(existing);
    }

    @Test
    void notApplicableWithoutJustification_throwsAndWritesNothing() {
        when(requirementRepository.findById(requirementId)).thenReturn(Optional.of(requirement));

        assertThatThrownBy(() -> service.setApplicability(user, organizationId, requirementId,
                new ComplianceApplicabilityRequest(false, null)))
                .isInstanceOf(ValidationException.class)
                .extracting("errorCode").isEqualTo(ExceptionDomainKazanError.VAL_COMPLIANCE_JUSTIFICATION_REQUIRED.getCode());

        verify(applicabilityRepository, never()).insertIfAbsent(any(), any(), anyBoolean(), any(), any());
    }

    @Test
    void unknownRequirement_throwsNotFoundAndWritesNothing() {
        when(requirementRepository.findById(requirementId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.setApplicability(user, organizationId, requirementId,
                new ComplianceApplicabilityRequest(true, null)))
                .isInstanceOf(NotFoundException.class);

        verify(applicabilityRepository, never()).insertIfAbsent(any(), any(), anyBoolean(), any(), any());
    }
}
