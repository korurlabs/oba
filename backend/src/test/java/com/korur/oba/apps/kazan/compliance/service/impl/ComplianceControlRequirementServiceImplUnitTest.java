package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlRequirementsRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceControlRequirementResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

@ExtendWith(MockitoExtension.class)
class ComplianceControlRequirementServiceImplUnitTest {

    private static final String ISO = "ISO27001:2022";

    private final UUID organizationId = UUID.randomUUID();
    private final UUID controlId = UUID.randomUUID();
    private final User user = User.builder().id(UUID.randomUUID()).build();
    private final ComplianceFramework iso = ComplianceFramework.builder().id(UUID.randomUUID()).key(ISO).build();
    private final ComplianceFramework other = ComplianceFramework.builder().id(UUID.randomUUID()).key("T-1").build();

    @Mock
    private ComplianceControlRepository controlRepository;

    @Mock
    private ComplianceControlValidator controlValidator;

    @Mock
    private ComplianceFrameworkValidator frameworkValidator;

    @Mock
    private ComplianceFrameworkMapper frameworkMapper;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private ComplianceControlRequirementServiceImpl service;

    private ComplianceRequirement dropped;
    private ComplianceRequirement kept;
    private ComplianceRequirement added;
    private ComplianceRequirement otherFramework;
    private ComplianceControl control;

    @BeforeEach
    void setUp() {
        dropped = requirement(iso);
        kept = requirement(iso);
        added = requirement(iso);
        otherFramework = requirement(other);
        control = ComplianceControl.builder().id(controlId).organizationId(organizationId).build();
        control.getRequirements().add(dropped);
        control.getRequirements().add(kept);
        control.getRequirements().add(otherFramework);
    }

    @Test
    void replace_swapsTheFrameworksLinksAndLeavesOtherFrameworks() {
        ComplianceControlRequirementsRequest request = new ComplianceControlRequirementsRequest(ISO,
                List.of(kept.getId(), added.getId(), kept.getId()));
        List<ComplianceControlRequirementResponse> responses = List.of();
        when(controlValidator.ensureControlExistsForUpdate(organizationId, controlId)).thenReturn(control);
        when(frameworkValidator.ensureFrameworkExists(ISO)).thenReturn(iso);
        when(frameworkValidator.ensureRequirementsInFramework(iso, Set.of(kept.getId(), added.getId()), controlId,
                organizationId)).thenReturn(List.of(kept, added));
        when(frameworkMapper.toControlRequirementResponses(List.of(kept, added))).thenReturn(responses);

        List<ComplianceControlRequirementResponse> result = service.setControlRequirements(user, organizationId,
                controlId, request);

        assertThat(result).isSameAs(responses);
        assertThat(control.getRequirements()).containsExactlyInAnyOrder(kept, added, otherFramework);
        verify(controlRepository).save(control);
    }

    @Test
    void emptyList_unlinksOnlyTheNamedFramework() {
        when(controlValidator.ensureControlExistsForUpdate(organizationId, controlId)).thenReturn(control);
        when(frameworkValidator.ensureFrameworkExists(ISO)).thenReturn(iso);
        when(frameworkValidator.ensureRequirementsInFramework(iso, Set.of(), controlId, organizationId))
                .thenReturn(List.of());

        service.setControlRequirements(user, organizationId, controlId,
                new ComplianceControlRequirementsRequest(ISO, List.of()));

        assertThat(control.getRequirements()).containsExactly(otherFramework);
        verify(controlRepository).save(control);
    }

    @Test
    void controlOfAnotherOrganization_throwsNotFoundAndSavesNothing() {
        when(controlValidator.ensureControlExistsForUpdate(organizationId, controlId)).thenThrow(
                new NotFoundException(ExceptionDomainKazanError.NOT_CONTROL_FOUND, Map.of("controlId", controlId)));

        assertThatThrownBy(() -> service.setControlRequirements(user, organizationId, controlId,
                new ComplianceControlRequirementsRequest(ISO, List.of(added.getId()))))
                .isInstanceOf(NotFoundException.class);

        verify(controlRepository, never()).save(any());
    }

    private static ComplianceRequirement requirement(ComplianceFramework framework) {
        return ComplianceRequirement.builder().id(UUID.randomUUID()).framework(framework).build();
    }
}
