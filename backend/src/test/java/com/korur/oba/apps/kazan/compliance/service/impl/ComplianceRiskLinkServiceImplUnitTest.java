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
import static org.mockito.Mockito.doThrow;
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
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceRiskMapperHelper;
import com.korur.oba.apps.kazan.compliance.repository.ComplianceRiskRepository;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Purpose:
 * Pins the link writes of a risk: each replaces one set the risk owns only after the validator checked the new targets,
 * keeps the requirements of other frameworks, and records the caller as the last editor.
 *
 * Bigger picture:
 * The join tables have no organization column, so the validators are the only guard against links into another
 * organization, and a risk often maps to several frameworks at once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@ExtendWith(MockitoExtension.class)
class ComplianceRiskLinkServiceImplUnitTest {

    // The organization that owns the risk.
    private final UUID organizationId = UUID.randomUUID();

    // The risk whose links every test replaces.
    private final UUID riskId = UUID.randomUUID();

    // The admin who changes the links.
    private final User user = User.builder().id(UUID.randomUUID()).build();

    // Saves the risk with its new links.
    @Mock
    private ComplianceRiskRepository riskRepository;

    // Finds the risk and checks requirements and vulnerabilities.
    @Mock
    private ComplianceRiskValidator riskValidator;

    // Checks that every asset belongs to the organization.
    @Mock
    private ComplianceAssetValidator assetValidator;

    // Resolves the framework key of a requirements replace.
    @Mock
    private ComplianceFrameworkValidator frameworkValidator;

    // Builds the answer after the write.
    @Mock
    private ComplianceRiskQueryService riskQueryService;

    // Records each replace of the links.
    @Mock
    private LoggingService loggingService;

    // The service under test, with mocked lookups and the real mapper helper.
    private ComplianceRiskLinkServiceImpl service;

    // The risk the validator finds, fresh for every test.
    private ComplianceRisk risk;

    /**
     * Purpose:
     * Builds the service with the real mapper helper, a fresh risk that the validator finds, and lets a save answer
     * the risk it was given.
     *
     * Bigger picture:
     * Every link write starts from the same lookup and save, so the tests only state what differs; the real helper
     * keeps the tests honest about which links stay.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        service = new ComplianceRiskLinkServiceImpl(riskRepository, riskValidator, frameworkValidator,
                new ComplianceRiskMapperHelper(assetValidator, riskValidator), riskQueryService, loggingService);
        risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).build();
        lenient().when(riskValidator.ensureRiskExists(organizationId, riskId)).thenReturn(risk);
        lenient().when(riskRepository.saveAndFlush(any(ComplianceRisk.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    /**
     * Purpose:
     * Pins that the new assets replace the old ones, the caller becomes the last editor and the risk is saved and
     * answered.
     *
     * Bigger picture:
     * A risk is a scenario on its assets, and the editor shows who last changed what the risk covers.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void setRiskAssets_replacesTheAssetsAndRecordsTheEditor() {
        ComplianceAsset kept = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        risk.getAssets().add(ComplianceAsset.builder().id(UUID.randomUUID()).build());
        when(assetValidator.ensureAssetsExist(organizationId, List.of(kept.getId()))).thenReturn(List.of(kept));

        service.setRiskAssets(user, organizationId, riskId,
                new ComplianceRiskAssetsRequest(List.of(kept.getId()), 0L));

        assertThat(risk.getAssets()).containsExactly(kept);
        assertThat(risk.getUpdatedBy()).isSameAs(user);
        verify(riskValidator).ensureVersion(organizationId, risk, 0L);
        verify(riskRepository).saveAndFlush(risk);
        verify(riskQueryService).toResponse(organizationId, risk);
    }

    /**
     * Purpose:
     * Pins that an asset of another organization is refused and the old links stay without a save.
     *
     * Bigger picture:
     * A link into another organization would leak its asset into this register.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void setRiskAssets_anAssetOfAnotherOrganization_changesNothing() {
        ComplianceAsset linked = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        risk.getAssets().add(linked);
        UUID foreign = UUID.randomUUID();
        when(assetValidator.ensureAssetsExist(organizationId, List.of(foreign)))
                .thenThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_FOUND, Map.of()));

        assertThatThrownBy(() -> service.setRiskAssets(user, organizationId, riskId,
                new ComplianceRiskAssetsRequest(List.of(foreign), 0L))).isInstanceOf(ValidationException.class);

        assertThat(risk.getAssets()).containsExactly(linked);
        verify(riskRepository, never()).saveAndFlush(any());
    }

    /**
     * Purpose:
     * Pins that a requirements replace for ISO/IEC 27001 swaps only its requirements and keeps the NIS2 one.
     *
     * Bigger picture:
     * One risk can be mapped to several frameworks, and editing one mapping must not erase the others.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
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
                new ComplianceRiskRequirementsRequest("ISO27001:2022", List.of(newIso.getId()), 0L));

        assertThat(risk.getRequirements()).containsExactlyInAnyOrder(keptNis2, newIso);
        assertThat(risk.getUpdatedBy()).isSameAs(user);
        verify(riskRepository).saveAndFlush(risk);
    }

    /**
     * Purpose:
     * Pins that the new vulnerabilities replace the old ones, the caller becomes the last editor and the risk is
     * answered.
     *
     * Bigger picture:
     * A vulnerability is what makes a risk scenario possible, so the links must follow what the admin chose.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void setRiskVulnerabilities_replacesTheVulnerabilities() {
        Vulnerability vulnerability = Vulnerability.builder().id(UUID.randomUUID()).build();
        risk.getVulnerabilities().add(Vulnerability.builder().id(UUID.randomUUID()).build());
        when(riskValidator.ensureVulnerabilitiesExist(organizationId, List.of(vulnerability.getId())))
                .thenReturn(List.of(vulnerability));

        service.setRiskVulnerabilities(user, organizationId, riskId,
                new ComplianceRiskVulnerabilitiesRequest(List.of(vulnerability.getId()), 0L));

        assertThat(risk.getVulnerabilities()).containsExactly(vulnerability);
        assertThat(risk.getUpdatedBy()).isSameAs(user);
        verify(riskQueryService).toResponse(organizationId, risk);
    }

    /**
     * Purpose:
     * Pins that each of the three link replaces refuses a stale risk version before any ID is resolved, keeps the old
     * links and saves nothing.
     *
     * Bigger picture:
     * A replace from an older screen would otherwise drop the links someone added meanwhile.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void everyLinkReplace_staleVersion_throwsConflictAndChangesNoLink() {
        ComplianceAsset linked = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        risk.getAssets().add(linked);
        doThrow(new ConflictException(ExceptionDomainKazanError.STA_COMPLIANCE_RISK_VERSION_OUTDATED, Map.of()))
                .when(riskValidator).ensureVersion(organizationId, risk, 1L);

        assertThatThrownBy(() -> service.setRiskAssets(user, organizationId, riskId,
                new ComplianceRiskAssetsRequest(List.of(), 1L))).isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.setRiskRequirements(user, organizationId, riskId,
                new ComplianceRiskRequirementsRequest("ISO27001:2022", List.of(), 1L)))
                .isInstanceOf(ConflictException.class);
        assertThatThrownBy(() -> service.setRiskVulnerabilities(user, organizationId, riskId,
                new ComplianceRiskVulnerabilitiesRequest(List.of(), 1L))).isInstanceOf(ConflictException.class);

        assertThat(risk.getAssets()).containsExactly(linked);
        verify(assetValidator, never()).ensureAssetsExist(any(), any());
        verify(frameworkValidator, never()).ensureFrameworkExists(any());
        verify(riskRepository, never()).saveAndFlush(any());
    }
}
