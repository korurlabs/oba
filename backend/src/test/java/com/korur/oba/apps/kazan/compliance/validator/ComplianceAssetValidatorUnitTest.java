package com.korur.oba.apps.kazan.compliance.validator;

// 1. Framework-level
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceAssetConstant;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetResourceType;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetStatus;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceAssetRepository;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The asset rules: a lookup never leaks another organization's asset, a list of IDs
 * must all be assets of the organization, the retirement reason follows the status,
 * and an asset that risks link to cannot be deleted.
 */
@ExtendWith(MockitoExtension.class)
class ComplianceAssetValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID assetId = UUID.randomUUID();

    @Mock
    private ComplianceAssetRepository assetRepository;

    @Mock
    private ComplianceRiskRepository riskRepository;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private ComplianceAssetValidator validator;

    private static void assertCode(Throwable exception, ExceptionDomainKazanError error) {
        assertThat(((ApplicationException) exception).getErrorCode()).isEqualTo(error.getCode());
    }

    @Nested
    class EnsureAssetExists {

        @Test
        void assetOfTheOrganization_returnsIt() {
            ComplianceAsset asset = ComplianceAsset.builder().id(assetId).build();
            when(assetRepository.findByIdAndOrganizationId(assetId, organizationId)).thenReturn(Optional.of(asset));

            assertThat(validator.ensureAssetExists(organizationId, assetId)).isSameAs(asset);
        }

        @Test
        void assetOfAnotherOrganization_throwsNotFound() {
            when(assetRepository.findByIdAndOrganizationId(assetId, organizationId)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureAssetExists(organizationId, assetId))
                    .isInstanceOf(NotFoundException.class)
                    .satisfies(exception -> assertCode(exception, ExceptionDomainKazanError.NOT_COMPLIANCE_ASSET_FOUND));
        }
    }

    @Nested
    class EnsureAssetsExist {

        @Test
        void noIds_returnsNoneWithoutAQuery() {
            assertThat(validator.ensureAssetsExist(organizationId, List.of())).isEmpty();
            verify(assetRepository, never()).findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId),
                    anyCollection());
        }

        @Test
        void allAssetsOfTheOrganization_returnsThemAndCountsDuplicatesOnce() {
            ComplianceAsset asset = ComplianceAsset.builder().id(assetId).build();
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(asset));

            assertThat(validator.ensureAssetsExist(organizationId, List.of(assetId, assetId))).containsExactly(asset);
        }

        @Test
        void anIdOfAnotherOrganization_throwsValidationNamingIt() {
            UUID foreign = UUID.randomUUID();
            ComplianceAsset asset = ComplianceAsset.builder().id(assetId).build();
            when(assetRepository.findByOrganizationIdAndIdInOrderByNumberAsc(eq(organizationId), anyCollection()))
                    .thenReturn(List.of(asset));

            assertThatThrownBy(() -> validator.ensureAssetsExist(organizationId, List.of(assetId, foreign)))
                    .isInstanceOfSatisfying(ValidationException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_FOUND);
                        assertThat(exception.getErrorValues())
                                .isEqualTo(Map.of(ComplianceAssetConstant.FIELD_ASSET_IDS, List.of(foreign)));
                    });
        }
    }

    @Nested
    class ValidateRetirement {

        @Test
        void retiredWithReasonOrActiveWithout_passes() {
            assertThatCode(() -> validator.validateRetirement(ComplianceAssetStatus.RETIRED, "Replaced"))
                    .doesNotThrowAnyException();
            assertThatCode(() -> validator.validateRetirement(ComplianceAssetStatus.ACTIVE, null))
                    .doesNotThrowAnyException();
        }

        @Test
        void retiredWithoutReason_throwsValidation() {
            assertThatThrownBy(() -> validator.validateRetirement(ComplianceAssetStatus.RETIRED, null))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_RETIREMENT_INCONSISTENT));
        }

        @Test
        void activeWithReason_throwsValidation() {
            assertThatThrownBy(() -> validator.validateRetirement(ComplianceAssetStatus.ACTIVE, "Replaced"))
                    .isInstanceOf(ValidationException.class)
                    .satisfies(exception -> assertCode(exception,
                            ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_RETIREMENT_INCONSISTENT));
        }
    }

    @Nested
    class EnsureDeletable {

        private final ComplianceAsset asset = ComplianceAsset.builder().id(assetId).organizationId(organizationId)
                .build();

        @Test
        void noRiskLinksToIt_passes() {
            when(riskRepository.findByOrganizationIdAndAssets_Id(organizationId, assetId)).thenReturn(List.of());

            assertThatCode(() -> validator.ensureDeletable(asset)).doesNotThrowAnyException();
        }

        @Test
        void risksLinkToIt_throwsConflictNamingTheirKeys() {
            when(riskRepository.findByOrganizationIdAndAssets_Id(organizationId, assetId)).thenReturn(List.of(
                    ComplianceRisk.builder().key("RSK-01").build(), ComplianceRisk.builder().key("RSK-04").build()));

            assertThatThrownBy(() -> validator.ensureDeletable(asset))
                    .isInstanceOfSatisfying(ConflictException.class, exception -> {
                        assertCode(exception, ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_HAS_RISKS);
                        assertThat(exception.getErrorValues()).isEqualTo(
                                Map.of(ComplianceAssetConstant.FIELD_RISK_KEYS, List.of("RSK-01", "RSK-04")));
                    });
        }

        @Test
        void discoveredAsset_throwsConflictWithoutAskingForRisks() {
            ComplianceAsset discovered = ComplianceAsset.builder().id(assetId).organizationId(organizationId)
                    .source(ComplianceAssetSource.AZURE).resourceType(ComplianceAssetResourceType.AZURE_KEY_VAULT)
                    .discoveryStatus(ComplianceAssetDiscoveryStatus.IN_SCOPE).build();

            assertThatThrownBy(() -> validator.ensureDeletable(discovered))
                    .isInstanceOfSatisfying(ConflictException.class, exception ->
                            assertCode(exception, ExceptionDomainKazanError.STA_COMPLIANCE_ASSET_DISCOVERED));
            verify(riskRepository, never()).findByOrganizationIdAndAssets_Id(organizationId, assetId);
        }
    }
}
