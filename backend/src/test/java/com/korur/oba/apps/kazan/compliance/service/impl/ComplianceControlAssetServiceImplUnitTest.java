package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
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
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlAssetsRequest;
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceAssetSummaryResponse;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetLevel;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceAssetCriticalityCalculator;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceAssetMapper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * The control-asset write: the assets a control protects are replaced after the
 * validator checked them, and the response carries each asset with its criticality.
 */
@ExtendWith(MockitoExtension.class)
class ComplianceControlAssetServiceImplUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID controlId = UUID.randomUUID();
    private final User user = User.builder().id(UUID.randomUUID()).build();

    @Mock
    private ComplianceControlRepository controlRepository;

    @Mock
    private ComplianceControlValidator controlValidator;

    @Mock
    private ComplianceAssetValidator assetValidator;

    @Mock
    private LoggingService loggingService;

    private ComplianceControlAssetServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ComplianceControlAssetServiceImpl(controlRepository, controlValidator, assetValidator,
                Mappers.getMapper(ComplianceAssetMapper.class), new ComplianceAssetCriticalityCalculator(),
                loggingService);
    }

    @Test
    void assetsOfTheOrganization_replaceTheLinksAndComeBackWithTheirCriticality() {
        ComplianceControl control = ComplianceControl.builder().id(controlId).organizationId(organizationId).build();
        control.getAssets().add(ComplianceAsset.builder().id(UUID.randomUUID()).build());
        ComplianceAsset rated = ComplianceAsset.builder().id(UUID.randomUUID()).key("AST-01").name("AKS")
                .confidentiality(ComplianceAssetLevel.HIGH).integrity(ComplianceAssetLevel.LOW)
                .availability(ComplianceAssetLevel.MEDIUM).build();
        ComplianceAsset unrated = ComplianceAsset.builder().id(UUID.randomUUID()).key("AST-02").name("Laptop")
                .confidentiality(ComplianceAssetLevel.HIGH).build();
        when(controlValidator.ensureControlExists(organizationId, controlId)).thenReturn(control);
        when(assetValidator.ensureAssetsExist(organizationId, List.of(rated.getId(), unrated.getId())))
                .thenReturn(List.of(rated, unrated));

        List<ComplianceAssetSummaryResponse> responses = service.setControlAssets(user, organizationId, controlId,
                new ComplianceControlAssetsRequest(List.of(rated.getId(), unrated.getId())));

        assertThat(control.getAssets()).containsExactlyInAnyOrder(rated, unrated);
        verify(controlRepository).saveAndFlush(control);
        assertThat(responses).containsExactly(
                new ComplianceAssetSummaryResponse(rated.getId(), "AST-01", "AKS", ComplianceAssetLevel.MEDIUM),
                new ComplianceAssetSummaryResponse(unrated.getId(), "AST-02", "Laptop", null));
    }

    @Test
    void anAssetOfAnotherOrganization_changesNothing() {
        ComplianceControl control = ComplianceControl.builder().id(controlId).organizationId(organizationId).build();
        UUID foreign = UUID.randomUUID();
        when(controlValidator.ensureControlExists(organizationId, controlId)).thenReturn(control);
        when(assetValidator.ensureAssetsExist(organizationId, List.of(foreign)))
                .thenThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_FOUND, Map.of()));

        assertThatThrownBy(() -> service.setControlAssets(user, organizationId, controlId,
                new ComplianceControlAssetsRequest(List.of(foreign)))).isInstanceOf(ValidationException.class);

        verify(controlRepository, never()).saveAndFlush(any());
    }
}
