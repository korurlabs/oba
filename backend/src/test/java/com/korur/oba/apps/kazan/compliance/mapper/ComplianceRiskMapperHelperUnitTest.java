package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins how {@link ComplianceRiskMapperHelper} resolves the asset, requirement and
 * vulnerability IDs of a risk write and changes the risk's link sets.
 *
 * Bigger picture:
 * The risk create and the risk update rely on this helper to keep the links
 * that stay, to replace the requirement links of every framework, to pass every validator
 * refusal on unchanged, to refuse a vulnerability that is no live one of the organization,
 * and to report how many links it added and removed, which the services log for the audit trail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class ComplianceRiskMapperHelperUnitTest {

    // The organization that owns the risk.
    private final UUID organizationId = UUID.randomUUID();

    // The risk whose links change.
    private final UUID riskId = UUID.randomUUID();

    // Loads the requested assets and refuses foreign IDs.
    @Mock
    private ComplianceAssetValidator assetValidator;

    // Loads the requested requirements and refuses unknown IDs.
    @Mock
    private ComplianceRiskValidator riskValidator;

    // Answers which live vulnerabilities of the organization exist.
    @Mock
    private VulnerabilityQueryService vulnerabilityQueryService;

    // Takes the refusal log, which the tests do not check.
    @Mock
    private LoggingService loggingService;

    // The helper under test, over the mocked validators and the mocked vulnerability reads.
    @InjectMocks
    private ComplianceRiskMapperHelper helper;

    // The risk, without links before each test.
    private ComplianceRisk risk;

    /**
     * Purpose:
     * Builds a risk of the organization without links.
     *
     * Bigger picture:
     * Each test adds only the links it needs, so it shows exactly what the helper changes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        risk = ComplianceRisk.builder().id(riskId).organizationId(organizationId).build();
    }

    /**
     * Purpose:
     * Checks that an asset replace drops the unwanted asset, keeps the wanted one matched by ID, adds the new one and
     * returns the linked assets with both counts.
     *
     * Bigger picture:
     * A risk is a scenario on exactly the assets the admin picked, and a kept link must not be rewritten.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replaceAssets_swapsTheAssetsAndCountsBoth() {
        ComplianceAsset dropped = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        ComplianceAsset kept = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        ComplianceAsset keptCopy = ComplianceAsset.builder().id(kept.getId()).build();
        ComplianceAsset added = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        risk.getAssets().add(dropped);
        risk.getAssets().add(kept);
        when(assetValidator.ensureAssetsExist(organizationId, List.of(kept.getId(), added.getId())))
                .thenReturn(List.of(keptCopy, added));

        ComplianceLinkReplacementInternal<ComplianceAsset> change = helper.replaceAssets(organizationId, risk,
                List.of(kept.getId(), added.getId()));

        assertThat(change.linked()).containsExactly(keptCopy, added);
        assertThat(change.added()).isEqualTo(1);
        assertThat(change.removed()).isEqualTo(1);
        assertThat(risk.getAssets()).containsExactlyInAnyOrder(kept, added);
    }

    /**
     * Purpose:
     * Checks that a new risk without links gets every requested asset and no removal is counted.
     *
     * Bigger picture:
     * A risk create links its assets through the same call as the asset replace.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replaceAssets_newRisk_linksEveryAsset() {
        ComplianceRisk fresh = ComplianceRisk.builder().build();
        ComplianceAsset first = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        ComplianceAsset second = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        when(assetValidator.ensureAssetsExist(organizationId, List.of(first.getId(), second.getId())))
                .thenReturn(List.of(first, second));

        ComplianceLinkReplacementInternal<ComplianceAsset> change = helper.replaceAssets(organizationId, fresh,
                List.of(first.getId(), second.getId()));

        assertThat(change.added()).isEqualTo(2);
        assertThat(change.removed()).isZero();
        assertThat(fresh.getAssets()).containsExactlyInAnyOrder(first, second);
    }

    /**
     * Purpose:
     * Checks that a foreign asset ID reaches the caller as the validator's error and no link changes.
     *
     * Bigger picture:
     * A risk must never point at another organization's asset, and a refused replace must leave the links as they were.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replaceAssets_foreignAsset_passesTheValidatorErrorOnAndChangesNothing() {
        ComplianceAsset linked = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        risk.getAssets().add(linked);
        UUID foreign = UUID.randomUUID();
        when(assetValidator.ensureAssetsExist(organizationId, List.of(foreign)))
                .thenThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_FOUND, Map.of()));

        assertThatThrownBy(() -> helper.replaceAssets(organizationId, risk, List.of(foreign)))
                .isInstanceOf(ValidationException.class);

        assertThat(risk.getAssets()).containsExactly(linked);
    }

    /**
     * Purpose:
     * Checks that a requirement replace makes the links exactly the requested set across every framework: a link left
     * out is removed whatever its framework, a kept one stays and a new one is added, with both counts.
     *
     * Bigger picture:
     * The request carries the full requirement set of the risk, so a requirement missing from it must stop deriving
     * controls for the risk, in any framework.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replaceRequirements_makesTheLinksExactlyTheRequestedSetAcrossFrameworks() {
        UUID iso = UUID.randomUUID();
        UUID nis2 = UUID.randomUUID();
        ComplianceRequirement oldIso = ComplianceRequirement.builder().id(UUID.randomUUID()).frameworkId(iso).build();
        ComplianceRequirement keptNis2 = ComplianceRequirement.builder().id(UUID.randomUUID()).frameworkId(nis2)
                .build();
        ComplianceRequirement newIso = ComplianceRequirement.builder().id(UUID.randomUUID()).frameworkId(iso).build();
        risk.getRequirements().add(oldIso);
        risk.getRequirements().add(keptNis2);
        when(riskValidator.ensureRequirementsExist(List.of(keptNis2.getId(), newIso.getId()), riskId, organizationId))
                .thenReturn(List.of(keptNis2, newIso));

        ComplianceLinkReplacementInternal<ComplianceRequirement> change = helper.replaceRequirements(organizationId,
                risk, List.of(keptNis2.getId(), newIso.getId()));

        assertThat(change.linked()).containsExactly(keptNis2, newIso);
        assertThat(change.added()).isEqualTo(1);
        assertThat(change.removed()).isEqualTo(1);
        assertThat(risk.getRequirements()).containsExactlyInAnyOrder(keptNis2, newIso);
    }

    /**
     * Purpose:
     * Checks that an empty requirement list unlinks every requirement of every framework.
     *
     * Bigger picture:
     * An empty list is the explicit way to unlink all, since the list is a full replace and never a delta.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replaceRequirements_emptyListUnlinksAll() {
        ComplianceRequirement oldIso = ComplianceRequirement.builder().id(UUID.randomUUID())
                .frameworkId(UUID.randomUUID()).build();
        ComplianceRequirement oldNis2 = ComplianceRequirement.builder().id(UUID.randomUUID())
                .frameworkId(UUID.randomUUID()).build();
        risk.getRequirements().add(oldIso);
        risk.getRequirements().add(oldNis2);
        when(riskValidator.ensureRequirementsExist(List.of(), riskId, organizationId)).thenReturn(List.of());

        ComplianceLinkReplacementInternal<ComplianceRequirement> change = helper.replaceRequirements(organizationId,
                risk, List.of());

        assertThat(change.added()).isZero();
        assertThat(change.removed()).isEqualTo(2);
        assertThat(risk.getRequirements()).isEmpty();
    }

    /**
     * Purpose:
     * Checks that a vulnerability replace drops the unwanted one, keeps the wanted one matched by ID and adds the new
     * one, with both counts.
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
    void replaceVulnerabilities_swapsTheVulnerabilitiesAndCountsBoth() {
        Vulnerability dropped = Vulnerability.builder().id(UUID.randomUUID()).build();
        Vulnerability kept = Vulnerability.builder().id(UUID.randomUUID()).build();
        Vulnerability keptCopy = Vulnerability.builder().id(kept.getId()).build();
        Vulnerability added = Vulnerability.builder().id(UUID.randomUUID()).build();
        risk.getVulnerabilities().add(dropped);
        risk.getVulnerabilities().add(kept);
        when(vulnerabilityQueryService.getEntitiesByIds(eq(organizationId), anyCollection()))
                .thenReturn(List.of(keptCopy, added));

        ComplianceLinkReplacementInternal<Vulnerability> change = helper.replaceVulnerabilities(organizationId, risk,
                List.of(kept.getId(), added.getId()));

        assertThat(change.linked()).containsExactly(keptCopy, added);
        assertThat(change.added()).isEqualTo(1);
        assertThat(change.removed()).isEqualTo(1);
        assertThat(risk.getVulnerabilities()).containsExactlyInAnyOrder(kept, added);
    }

    /**
     * Purpose:
     * Checks that a deleted or foreign vulnerability ID fails with KAZ_VAL_071 naming it in the error values, and no
     * link changes.
     *
     * Bigger picture:
     * A risk must never cite a vulnerability another organization owns or one that is gone, and the client can point
     * the user at the one wrong vulnerability.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-07
     */
    @Test
    void replaceVulnerabilities_unknownVulnerability_throwsValidationNamingItAndChangesNothing() {
        Vulnerability linked = Vulnerability.builder().id(UUID.randomUUID()).build();
        risk.getVulnerabilities().add(linked);
        UUID unknown = UUID.randomUUID();
        when(vulnerabilityQueryService.getEntitiesByIds(eq(organizationId), anyCollection())).thenReturn(List.of());

        assertThatThrownBy(() -> helper.replaceVulnerabilities(organizationId, risk, List.of(unknown)))
                .isInstanceOfSatisfying(ValidationException.class, exception -> {
                    assertThat(exception.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_VULNERABILITY_NOT_FOUND.getCode());
                    assertThat(exception.getErrorValues()).isEqualTo(
                            Map.of(ComplianceRiskConstant.FIELD_VULNERABILITY_IDS, List.of(unknown)));
                });

        assertThat(risk.getVulnerabilities()).containsExactly(linked);
    }

    /**
     * Purpose:
     * Checks that an empty vulnerability list unlinks every vulnerability without reading any.
     *
     * Bigger picture:
     * An empty list is the full set the admin wants, so it is valid and clears the links.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Test
    void replaceVulnerabilities_noIds_unlinksAllWithoutReading() {
        Vulnerability linked = Vulnerability.builder().id(UUID.randomUUID()).build();
        risk.getVulnerabilities().add(linked);

        ComplianceLinkReplacementInternal<Vulnerability> change = helper.replaceVulnerabilities(organizationId, risk,
                List.of());

        assertThat(change.linked()).isEmpty();
        assertThat(change.removed()).isEqualTo(1);
        assertThat(risk.getVulnerabilities()).isEmpty();
        verify(vulnerabilityQueryService, never()).getEntitiesByIds(eq(organizationId), anyCollection());
    }

    /**
     * Purpose:
     * Checks that a list naming a live vulnerability of the organization twice links it once.
     *
     * Bigger picture:
     * A repeated ID in a request is harmless, so it must not count as a missing vulnerability.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Test
    void replaceVulnerabilities_duplicateId_linksItOnce() {
        UUID id = UUID.randomUUID();
        Vulnerability vulnerability = Vulnerability.builder().id(id).build();
        when(vulnerabilityQueryService.getEntitiesByIds(eq(organizationId), anyCollection()))
                .thenReturn(List.of(vulnerability));

        ComplianceLinkReplacementInternal<Vulnerability> change = helper.replaceVulnerabilities(organizationId, risk,
                List.of(id, id));

        assertThat(change.linked()).containsExactly(vulnerability);
        assertThat(change.added()).isEqualTo(1);
        assertThat(risk.getVulnerabilities()).containsExactly(vulnerability);
    }
}
