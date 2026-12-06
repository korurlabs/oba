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
import static org.mockito.Mockito.doThrow;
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
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceControlRepository;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceControlValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins the control to asset write: the assets a control protects are replaced only after the validator checked them,
 * and the answer carries each asset with the criticality derived from its ratings.
 *
 * Bigger picture:
 * The join table has no organization column, so the validator is the only guard that keeps a control from protecting an
 * asset of another organization.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceControlAssetServiceImplUnitTest {

    // The organization that owns the control.
    private final UUID organizationId = UUID.randomUUID();

    // The control whose assets every test replaces.
    private final UUID controlId = UUID.randomUUID();

    // The admin who replaces the assets.
    private final User user = User.builder().id(UUID.randomUUID()).build();

    // Saves the control with its new asset links.
    @Mock
    private ComplianceControlRepository controlRepository;

    // Finds the control within the organization.
    @Mock
    private ComplianceControlValidator controlValidator;

    // Checks that every asset belongs to the organization.
    @Mock
    private ComplianceAssetValidator assetValidator;

    // Needed to build the real mapper helper; the asset replace never resolves a requirement.
    @Mock
    private ComplianceFrameworkValidator frameworkValidator;

    // Records each replace of the links.
    @Mock
    private LoggingService loggingService;

    // The service under test, with the real mapper and criticality calculator.
    private ComplianceControlAssetServiceImpl service;

    /**
     * Purpose:
     * Builds the service with mocked lookups and the real mapper helper, asset mapper and criticality calculator.
     *
     * Bigger picture:
     * The real calculator lets the test pin the criticality a client sees for each linked asset, and the real helper
     * which links stay.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceControlAssetServiceImpl(controlRepository, controlValidator,
                new ComplianceControlMapperHelper(frameworkValidator, assetValidator), Mappers.getMapper(ComplianceAssetMapper.class), new ComplianceAssetCriticalityCalculator(),
                loggingService);
    }

    /**
     * Purpose:
     * Pins that valid assets replace the old links, the control is saved, and each asset comes back with its
     * criticality, or none while a rating is missing.
     *
     * Bigger picture:
     * A control lists what it protects, and the criticality shows which of those assets matter most in a review.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void assetsOfTheOrganization_replaceTheLinksAndComeBackWithTheirCriticality() {
        ComplianceControl control = ComplianceControl.builder().id(controlId).organizationId(organizationId).build();
        control.getAssets().add(ComplianceAsset.builder().id(UUID.randomUUID()).build());
        ComplianceAsset rated = ComplianceAsset.builder().id(UUID.randomUUID()).key("AST-01").name("AKS")
                .confidentiality(ComplianceAssetLevel.HIGH).integrity(ComplianceAssetLevel.LOW)
                .availability(ComplianceAssetLevel.MEDIUM).build();
        ComplianceAsset unrated = ComplianceAsset.builder().id(UUID.randomUUID()).key("AST-02").name("Laptop")
                .confidentiality(ComplianceAssetLevel.HIGH).build();
        when(controlValidator.ensureControlExistsForUpdate(organizationId, controlId)).thenReturn(control);
        when(assetValidator.ensureAssetsExist(organizationId, List.of(rated.getId(), unrated.getId())))
                .thenReturn(List.of(rated, unrated));

        List<ComplianceAssetSummaryResponse> responses = service.setControlAssets(user, organizationId, controlId,
                new ComplianceControlAssetsRequest(List.of(rated.getId(), unrated.getId()), 0L));

        assertThat(control.getAssets()).containsExactlyInAnyOrder(rated, unrated);
        verify(controlValidator).ensureVersion(organizationId, control, 0L);
        verify(controlRepository).saveAndFlush(control);
        assertThat(responses).containsExactly(
                new ComplianceAssetSummaryResponse(rated.getId(), "AST-01", "AKS", ComplianceAssetLevel.MEDIUM),
                new ComplianceAssetSummaryResponse(unrated.getId(), "AST-02", "Laptop", null));
    }

    /**
     * Purpose:
     * Pins that an asset of another organization is refused and the control is not saved.
     *
     * Bigger picture:
     * Linking a foreign asset would leak its name into another organization, so the refusal must come before any write.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void anAssetOfAnotherOrganization_changesNothing() {
        ComplianceControl control = ComplianceControl.builder().id(controlId).organizationId(organizationId).build();
        UUID foreign = UUID.randomUUID();
        when(controlValidator.ensureControlExistsForUpdate(organizationId, controlId)).thenReturn(control);
        when(assetValidator.ensureAssetsExist(organizationId, List.of(foreign)))
                .thenThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_FOUND, Map.of()));

        assertThatThrownBy(() -> service.setControlAssets(user, organizationId, controlId,
                new ComplianceControlAssetsRequest(List.of(foreign), 0L))).isInstanceOf(ValidationException.class);

        verify(controlRepository, never()).saveAndFlush(any());
    }

    /**
     * Purpose:
     * Pins that a stale control version is refused before any asset is resolved or any link changes.
     *
     * Bigger picture:
     * A replace from an older screen would otherwise drop the assets someone linked meanwhile.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void staleVersion_throwsConflictAndChangesNoLink() {
        ComplianceControl control = ComplianceControl.builder().id(controlId).organizationId(organizationId)
                .version(3L).build();
        ComplianceAsset kept = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        control.getAssets().add(kept);
        when(controlValidator.ensureControlExistsForUpdate(organizationId, controlId)).thenReturn(control);
        doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_CONTROL_VERSION_OUTDATED, Map.of()))
                .when(controlValidator).ensureVersion(organizationId, control, 2L);

        assertThatThrownBy(() -> service.setControlAssets(user, organizationId, controlId,
                new ComplianceControlAssetsRequest(List.of(), 2L))).isInstanceOf(ConflictException.class);

        assertThat(control.getAssets()).containsExactly(kept);
        verify(assetValidator, never()).ensureAssetsExist(any(), any());
        verify(controlRepository, never()).saveAndFlush(any());
    }
}
