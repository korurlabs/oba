package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceRiskRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskApproval;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskTreatment;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * The risk writes: every write checks the approval and the acceptance on the fields
 * the request sets and the assets against the organization, a new risk gets its number
 * and key before its first flush, and an update replaces the assets.
 */
@ExtendWith(MockitoExtension.class)
class ComplianceRiskServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID riskId = UUID.randomUUID();
    private final User user = User.builder().id(UUID.randomUUID()).build();
    private final ComplianceAsset asset = ComplianceAsset.builder().id(UUID.randomUUID()).build();

    @Mock
    private ComplianceRiskRepository riskRepository;

    @Mock
    private ComplianceRiskValidator riskValidator;

    @Mock
    private ComplianceAssetValidator assetValidator;

    @Mock
    private ComplianceRiskQueryService riskQueryService;

    @Mock
    private ComplianceSettingService settingService;

    @Mock
    private ComplianceSettingQueryService settingQueryService;

    @Mock
    private LoggingService loggingService;

    private ComplianceRiskServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ComplianceRiskServiceImpl(riskRepository, Mappers.getMapper(ComplianceRiskMapper.class),
                riskValidator, assetValidator, riskQueryService, settingService, settingQueryService, loggingService);
        lenient().when(riskRepository.saveAndFlush(any(ComplianceRisk.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private ComplianceRiskRequest request(ComplianceRiskTreatment treatment, String justification) {
        return new ComplianceRiskRequest("Leak", "Data", null, "CISO", 4, 3, treatment, null,
                ComplianceRiskLevel.LOW, ComplianceRiskStatus.OPEN, ComplianceRiskApproval.APPROVED,
                LocalDate.of(2026, 11, 18), "Ada Lovelace (CISO)", justification, List.of(asset.getId()));
    }

    private ComplianceRisk saved() {
        ArgumentCaptor<ComplianceRisk> captor = ArgumentCaptor.forClass(ComplianceRisk.class);
        verify(riskRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    @Nested
    class CreateRisk {

        @Test
        void validRequest_checksTheAssessmentAndIssuesTheKeyBeforeTheFlush() {
            when(assetValidator.ensureAssetsExist(organizationId, List.of(asset.getId()))).thenReturn(List.of(asset));
            when(settingService.nextRiskNumber(organizationId)).thenReturn(4);
            when(settingQueryService.getRiskKeyPrefix(organizationId)).thenReturn("KRSK");

            service.createRisk(user, organizationId, request(ComplianceRiskTreatment.REDUCTION, null));

            ComplianceRisk risk = saved();
            assertThat(risk.getOrganizationId()).isEqualTo(organizationId);
            assertThat(risk.getNumber()).isEqualTo(4);
            assertThat(risk.getKey()).isEqualTo("KRSK-04");
            assertThat(risk.getAssets()).containsExactly(asset);
            assertThat(risk.getCreatedBy()).isSameAs(user);
            assertThat(risk.getUpdatedBy()).isSameAs(user);
            InOrder order = inOrder(riskValidator, settingService, riskRepository, riskQueryService);
            order.verify(riskValidator).validateApproval(ComplianceRiskApproval.APPROVED, LocalDate.of(2026, 11, 18),
                    "Ada Lovelace (CISO)");
            order.verify(riskValidator).validateAcceptance(ComplianceRiskTreatment.REDUCTION, null);
            order.verify(settingService).nextRiskNumber(organizationId);
            order.verify(riskRepository).saveAndFlush(risk);
            order.verify(riskQueryService).toResponse(organizationId, risk);
        }

        @Test
        void acceptanceWithoutJustification_isRefusedBeforeANumberIsIssued() {
            doThrow(new ValidationException(
                    ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_ACCEPTANCE_JUSTIFICATION_REQUIRED, Map.of()))
                    .when(riskValidator).validateAcceptance(ComplianceRiskTreatment.ACCEPTANCE, null);

            assertThatThrownBy(() -> service.createRisk(user, organizationId,
                    request(ComplianceRiskTreatment.ACCEPTANCE, null))).isInstanceOf(ValidationException.class);

            verify(settingService, never()).nextRiskNumber(organizationId);
            verify(riskRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class UpdateRisk {

        @Test
        void validRequest_replacesTheAssetsAndKeepsTheKey() {
            ComplianceAsset old = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).number(2)
                    .key("KRSK-02").build();
            risk.getAssets().add(old);
            when(riskValidator.ensureRiskExists(organizationId, riskId)).thenReturn(risk);
            when(assetValidator.ensureAssetsExist(organizationId, List.of(asset.getId()))).thenReturn(List.of(asset));

            service.updateRisk(user, organizationId, riskId, request(ComplianceRiskTreatment.REDUCTION, null));

            ComplianceRisk updated = saved();
            assertThat(updated.getAssets()).containsExactly(asset);
            assertThat(updated.getKey()).isEqualTo("KRSK-02");
            assertThat(updated.getTitle()).isEqualTo("Leak");
            assertThat(updated.getUpdatedBy()).isSameAs(user);
            verify(riskValidator).validateAcceptance(ComplianceRiskTreatment.REDUCTION, null);
        }
    }

    @Nested
    class DeleteRisk {

        @Test
        void riskOfTheOrganization_isMarkedDeletedWithoutRemovingItsLinks() {
            ComplianceRisk risk = ComplianceRisk.builder().id(riskId).build();
            when(riskValidator.ensureRiskExists(organizationId, riskId)).thenReturn(risk);

            service.deleteRisk(user, organizationId, riskId);

            verify(riskRepository).deleteByIdWithoutRelations(riskId);
            verify(riskRepository, never()).delete(any(ComplianceRisk.class));
        }
    }
}
