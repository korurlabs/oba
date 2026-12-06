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
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskAssetsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskRequirementsRequest;
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskVulnerabilitiesRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * The link writes of a risk: each replaces one set the risk owns after the validator
 * checked the new targets, keeps the requirements of other frameworks, and records the
 * caller as the last editor.
 */
@ExtendWith(MockitoExtension.class)
class ComplianceRiskLinkServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID riskId = UUID.randomUUID();
    private final User user = User.builder().id(UUID.randomUUID()).build();

    @Mock
    private ComplianceRiskRepository riskRepository;

    @Mock
    private ComplianceRiskValidator riskValidator;

    @Mock
    private ComplianceAssetValidator assetValidator;

    @Mock
    private ComplianceFrameworkValidator frameworkValidator;

    @Mock
    private ComplianceRiskQueryService riskQueryService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private ComplianceRiskLinkServiceImpl service;

    private ComplianceRisk risk;

    @BeforeEach
    void setUp() {
        risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).build();
        lenient().when(riskValidator.ensureRiskExists(organizationId, riskId)).thenReturn(risk);
        lenient().when(riskRepository.saveAndFlush(any(ComplianceRisk.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void setRiskAssets_replacesTheAssetsAndRecordsTheEditor() {
        ComplianceAsset kept = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        risk.getAssets().add(ComplianceAsset.builder().id(UUID.randomUUID()).build());
        when(assetValidator.ensureAssetsExist(organizationId, List.of(kept.getId()))).thenReturn(List.of(kept));

        service.setRiskAssets(user, organizationId, riskId, new ComplianceRiskAssetsRequest(List.of(kept.getId())));

        assertThat(risk.getAssets()).containsExactly(kept);
        assertThat(risk.getUpdatedBy()).isSameAs(user);
        verify(riskRepository).saveAndFlush(risk);
        verify(riskQueryService).toResponse(organizationId, risk);
    }

    @Test
    void setRiskAssets_anAssetOfAnotherOrganization_changesNothing() {
        ComplianceAsset linked = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        risk.getAssets().add(linked);
        UUID foreign = UUID.randomUUID();
        when(assetValidator.ensureAssetsExist(organizationId, List.of(foreign)))
                .thenThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_FOUND, Map.of()));

        assertThatThrownBy(() -> service.setRiskAssets(user, organizationId, riskId,
                new ComplianceRiskAssetsRequest(List.of(foreign)))).isInstanceOf(ValidationException.class);

        assertThat(risk.getAssets()).containsExactly(linked);
        verify(riskRepository, never()).saveAndFlush(any());
    }

    @Test
    void setRiskRequirements_replacesOnlyTheRequirementsOfTheNamedFramework() {
        ComplianceFramework iso = ComplianceFramework.builder().id(UUID.randomUUID()).key("ISO27001:2022").build();
        ComplianceFramework nis2 = ComplianceFramework.builder().id(UUID.randomUUID()).key("NIS2").build();
        ComplianceRequirement oldIso = ComplianceRequirement.builder().id(UUID.randomUUID()).framework(iso).build();
        ComplianceRequirement keptNis2 = ComplianceRequirement.builder().id(UUID.randomUUID()).framework(nis2).build();
        ComplianceRequirement newIso = ComplianceRequirement.builder().id(UUID.randomUUID()).framework(iso).build();
        risk.getRequirements().add(oldIso);
        risk.getRequirements().add(keptNis2);
        when(frameworkValidator.ensureFrameworkExists("ISO27001:2022")).thenReturn(iso);
        when(riskValidator.ensureRequirementsInFramework(iso, List.of(newIso.getId()), riskId, organizationId))
                .thenReturn(List.of(newIso));

        service.setRiskRequirements(user, organizationId, riskId,
                new ComplianceRiskRequirementsRequest("ISO27001:2022", List.of(newIso.getId())));

        assertThat(risk.getRequirements()).containsExactlyInAnyOrder(keptNis2, newIso);
        assertThat(risk.getUpdatedBy()).isSameAs(user);
        verify(riskRepository).saveAndFlush(risk);
    }

    @Test
    void setRiskVulnerabilities_replacesTheVulnerabilities() {
        Vulnerability vulnerability = Vulnerability.builder().id(UUID.randomUUID()).build();
        risk.getVulnerabilities().add(Vulnerability.builder().id(UUID.randomUUID()).build());
        when(riskValidator.ensureVulnerabilitiesExist(organizationId, List.of(vulnerability.getId())))
                .thenReturn(List.of(vulnerability));

        service.setRiskVulnerabilities(user, organizationId, riskId,
                new ComplianceRiskVulnerabilitiesRequest(List.of(vulnerability.getId())));

        assertThat(risk.getVulnerabilities()).containsExactly(vulnerability);
        assertThat(risk.getUpdatedBy()).isSameAs(user);
        verify(riskQueryService).toResponse(organizationId, risk);
    }
}
