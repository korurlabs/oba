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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceAssetRequest;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceAssetQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceSettingService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * The asset writes: a new asset gets its number and key before its first flush and
 * starts ACTIVE, an update keeps the status when none is given, every write checks the
 * retirement reason, and a delete asks the validator first.
 */
@ExtendWith(MockitoExtension.class)
class ComplianceAssetServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID assetId = UUID.randomUUID();
    private final User user = User.builder().id(UUID.randomUUID()).build();

    @Mock
    private ComplianceAssetRepository assetRepository;

    @Mock
    private ComplianceAssetValidator assetValidator;

    @Mock
    private ComplianceAssetQueryService assetQueryService;

    @Mock
    private ComplianceSettingService settingService;

    @Mock
    private ComplianceSettingQueryService settingQueryService;

    @Mock
    private LoggingService loggingService;

    private ComplianceAssetServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ComplianceAssetServiceImpl(assetRepository, Mappers.getMapper(ComplianceAssetMapper.class),
                assetValidator, assetQueryService, settingService, settingQueryService, loggingService);
        lenient().when(assetRepository.saveAndFlush(any(ComplianceAsset.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static ComplianceAssetRequest request(ComplianceAssetStatus status, String retirementReason) {
        return new ComplianceAssetRequest("  AKS production  ", ComplianceAssetCategory.INFRASTRUCTURE, "Lead Engineer",
                "Azure", ComplianceAssetLevel.HIGH, ComplianceAssetLevel.MEDIUM, ComplianceAssetLevel.LOW, null,
                status, retirementReason);
    }

    private ComplianceAsset stored(ComplianceAssetStatus status) {
        return ComplianceAsset.builder().id(assetId).organizationId(organizationId).number(3).key("AST-03")
                .name("old").status(status).build();
    }

    private ComplianceAsset saved() {
        ArgumentCaptor<ComplianceAsset> captor = ArgumentCaptor.forClass(ComplianceAsset.class);
        verify(assetRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    @Nested
    class CreateAsset {

        @Test
        void noStatus_startsActiveWithItsKeyBeforeTheFlush() {
            when(settingService.nextAssetNumber(organizationId)).thenReturn(7);
            when(settingQueryService.getAssetKeyPrefix(organizationId)).thenReturn("AST");

            service.createAsset(user, organizationId, request(null, null));

            ComplianceAsset asset = saved();
            assertThat(asset.getOrganizationId()).isEqualTo(organizationId);
            assertThat(asset.getNumber()).isEqualTo(7);
            assertThat(asset.getKey()).isEqualTo("AST-07");
            assertThat(asset.getStatus()).isEqualTo(ComplianceAssetStatus.ACTIVE);
            assertThat(asset.getName()).isEqualTo("AKS production");
            assertThat(asset.getCreatedBy()).isSameAs(user);
            assertThat(asset.getUpdatedBy()).isSameAs(user);
            InOrder order = inOrder(assetValidator, settingService, assetRepository, assetQueryService);
            order.verify(assetValidator).validateRetirement(ComplianceAssetStatus.ACTIVE, null);
            order.verify(settingService).nextAssetNumber(organizationId);
            order.verify(assetRepository).saveAndFlush(asset);
            order.verify(assetQueryService).toResponse(organizationId, asset);
        }

        @Test
        void arabicDefaultLocale_keyDigitsStayAscii() {
            Locale before = Locale.getDefault();
            Locale.setDefault(Locale.forLanguageTag("ar-EG"));
            try {
                when(settingService.nextAssetNumber(organizationId)).thenReturn(12);
                when(settingQueryService.getAssetKeyPrefix(organizationId)).thenReturn("AST");

                service.createAsset(user, organizationId, request(null, null));

                assertThat(saved().getKey()).isEqualTo("AST-12");
            } finally {
                Locale.setDefault(before);
            }
        }

        @Test
        void retiredWithoutReason_isRefusedBeforeANumberIsIssued() {
            doThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_RETIREMENT_INCONSISTENT,
                    Map.of())).when(assetValidator).validateRetirement(ComplianceAssetStatus.RETIRED, null);

            assertThatThrownBy(() -> service.createAsset(user, organizationId,
                    request(ComplianceAssetStatus.RETIRED, null))).isInstanceOf(ValidationException.class);

            verify(settingService, never()).nextAssetNumber(organizationId);
            verify(assetRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    class UpdateAsset {

        @Test
        void noStatus_keepsTheCurrentStatusAndRecordsTheEditor() {
            ComplianceAsset asset = stored(ComplianceAssetStatus.RETIRED);
            asset.setRetirementReason("Replaced");
            when(assetValidator.ensureAssetExists(organizationId, assetId)).thenReturn(asset);

            service.updateAsset(user, organizationId, assetId, request(null, "Replaced by AKS"));

            ComplianceAsset updated = saved();
            assertThat(updated.getStatus()).isEqualTo(ComplianceAssetStatus.RETIRED);
            assertThat(updated.getRetirementReason()).isEqualTo("Replaced by AKS");
            assertThat(updated.getKey()).isEqualTo("AST-03");
            assertThat(updated.getUpdatedBy()).isSameAs(user);
            verify(assetValidator).validateRetirement(ComplianceAssetStatus.RETIRED, "Replaced by AKS");
        }

        @Test
        void givenStatus_replacesTheCurrentStatus() {
            when(assetValidator.ensureAssetExists(organizationId, assetId))
                    .thenReturn(stored(ComplianceAssetStatus.ACTIVE));

            service.updateAsset(user, organizationId, assetId, request(ComplianceAssetStatus.RETIRED, "Gone"));

            assertThat(saved().getStatus()).isEqualTo(ComplianceAssetStatus.RETIRED);
            verify(assetValidator).validateRetirement(ComplianceAssetStatus.RETIRED, "Gone");
        }
    }

    @Nested
    class DeleteAsset {

        @Test
        void deletableAsset_isDeletedAndFlushed() {
            ComplianceAsset asset = stored(ComplianceAssetStatus.ACTIVE);
            when(assetValidator.ensureAssetExists(organizationId, assetId)).thenReturn(asset);

            service.deleteAsset(user, organizationId, assetId);

            InOrder order = inOrder(assetValidator, assetRepository);
            order.verify(assetValidator).ensureDeletable(asset);
            order.verify(assetRepository).delete(asset);
            order.verify(assetRepository).flush();
        }

        @Test
        void assetRisksLinkTo_isNotDeleted() {
            ComplianceAsset asset = stored(ComplianceAssetStatus.ACTIVE);
            when(assetValidator.ensureAssetExists(organizationId, assetId)).thenReturn(asset);
            doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_HAS_RISKS, Map.of()))
                    .when(assetValidator).ensureDeletable(asset);

            assertThatThrownBy(() -> service.deleteAsset(user, organizationId, assetId))
                    .isInstanceOf(ConflictException.class);

            verify(assetRepository, never()).delete(any(ComplianceAsset.class));
        }

        @Test
        void assetWithLinkedParts_setsThePartsBackToNewBeforeTheDelete() {
            ComplianceAsset asset = stored(ComplianceAssetStatus.ACTIVE);
            ComplianceAsset part = ComplianceAsset.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .source(ComplianceAssetSource.GITHUB).resourceType(ComplianceAssetResourceType.GITHUB_REPOSITORY)
                    .discoveryStatus(ComplianceAssetDiscoveryStatus.LINKED).partOf(asset).reviewNote("docs")
                    .reviewedBy(user).build();
            when(assetValidator.ensureAssetExists(organizationId, assetId)).thenReturn(asset);
            when(assetRepository.findByOrganizationIdAndPartOf_Id(organizationId, assetId)).thenReturn(List.of(part));

            service.deleteAsset(user, organizationId, assetId);

            assertThat(part.getDiscoveryStatus()).isEqualTo(ComplianceAssetDiscoveryStatus.NEW);
            assertThat(part.getPartOf()).isNull();
            assertThat(part.getReviewNote()).isNull();
            assertThat(part.getReviewedBy()).isNull();
            InOrder order = inOrder(assetValidator, assetRepository);
            order.verify(assetValidator).ensureDeletable(asset);
            order.verify(assetRepository).saveAllAndFlush(List.of(part));
            order.verify(assetRepository).delete(asset);
        }

        @Test
        void assetWithoutParts_savesNoParts() {
            ComplianceAsset asset = stored(ComplianceAssetStatus.ACTIVE);
            when(assetValidator.ensureAssetExists(organizationId, assetId)).thenReturn(asset);
            when(assetRepository.findByOrganizationIdAndPartOf_Id(organizationId, assetId)).thenReturn(List.of());

            service.deleteAsset(user, organizationId, assetId);

            verify(assetRepository, never()).saveAllAndFlush(any());
            verify(assetRepository).delete(asset);
        }
    }
}
