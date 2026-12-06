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
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.vulnerability.entity.Vulnerability;
import com.korur.oba.dojo.exception.internal.business.ValidationException;

/**
 * Purpose:
 * Pins how {@link ComplianceRiskMapperHelper} resolves the asset, requirement and
 * vulnerability IDs of a risk write and changes the risk's link sets.
 *
 * Bigger picture:
 * The risk create and the three link endpoints rely on this helper to keep the links
 * that stay, to leave the links of other frameworks alone, to pass every validator
 * refusal on unchanged and to report how many links it added and removed, which the
 * services log for the audit trail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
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

    // Loads the requested requirements and vulnerabilities and refuses unknown IDs.
    @Mock
    private ComplianceRiskValidator riskValidator;

    // The helper under test, over the mocked validators.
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

        ComplianceLinkReplacement<ComplianceAsset> change = helper.replaceAssets(organizationId, risk,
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

        ComplianceLinkReplacement<ComplianceAsset> change = helper.replaceAssets(organizationId, fresh,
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
     * Checks that a requirement replace swaps only the links of the named framework and keeps the other framework's
     * link, with both counts.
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
    void replaceRequirements_swapsOnlyTheNamedFrameworksLinks() {
        ComplianceFramework iso = ComplianceFramework.builder().id(UUID.randomUUID()).key("ISO27001:2022").build();
        ComplianceFramework nis2 = ComplianceFramework.builder().id(UUID.randomUUID()).key("NIS2").build();
        ComplianceRequirement oldIso = ComplianceRequirement.builder().id(UUID.randomUUID()).framework(iso).build();
        ComplianceRequirement keptNis2 = ComplianceRequirement.builder().id(UUID.randomUUID()).framework(nis2).build();
        ComplianceRequirement newIso = ComplianceRequirement.builder().id(UUID.randomUUID()).framework(iso).build();
        risk.getRequirements().add(oldIso);
        risk.getRequirements().add(keptNis2);
        when(riskValidator.ensureRequirementsInFramework(iso, List.of(newIso.getId()), riskId, organizationId))
                .thenReturn(List.of(newIso));

        ComplianceLinkReplacement<ComplianceRequirement> change = helper.replaceRequirements(organizationId, risk,
                iso, List.of(newIso.getId()));

        assertThat(change.linked()).containsExactly(newIso);
        assertThat(change.added()).isEqualTo(1);
        assertThat(change.removed()).isEqualTo(1);
        assertThat(risk.getRequirements()).containsExactlyInAnyOrder(keptNis2, newIso);
    }

    /**
     * Purpose:
     * Checks that an empty requirement list clears the named framework's links only.
     *
     * Bigger picture:
     * An admin who unticks every requirement of one framework still keeps the mapping to the others.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replaceRequirements_emptyListClearsOnlyTheFramework() {
        ComplianceFramework iso = ComplianceFramework.builder().id(UUID.randomUUID()).key("ISO27001:2022").build();
        ComplianceFramework nis2 = ComplianceFramework.builder().id(UUID.randomUUID()).key("NIS2").build();
        ComplianceRequirement oldIso = ComplianceRequirement.builder().id(UUID.randomUUID()).framework(iso).build();
        ComplianceRequirement keptNis2 = ComplianceRequirement.builder().id(UUID.randomUUID()).framework(nis2).build();
        risk.getRequirements().add(oldIso);
        risk.getRequirements().add(keptNis2);
        when(riskValidator.ensureRequirementsInFramework(iso, List.of(), riskId, organizationId))
                .thenReturn(List.of());

        ComplianceLinkReplacement<ComplianceRequirement> change = helper.replaceRequirements(organizationId, risk,
                iso, List.of());

        assertThat(change.added()).isZero();
        assertThat(change.removed()).isEqualTo(1);
        assertThat(risk.getRequirements()).containsExactly(keptNis2);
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
        when(riskValidator.ensureVulnerabilitiesExist(organizationId, List.of(kept.getId(), added.getId())))
                .thenReturn(List.of(keptCopy, added));

        ComplianceLinkReplacement<Vulnerability> change = helper.replaceVulnerabilities(organizationId, risk,
                List.of(kept.getId(), added.getId()));

        assertThat(change.linked()).containsExactly(keptCopy, added);
        assertThat(change.added()).isEqualTo(1);
        assertThat(change.removed()).isEqualTo(1);
        assertThat(risk.getVulnerabilities()).containsExactlyInAnyOrder(kept, added);
    }

    /**
     * Purpose:
     * Checks that a deleted or foreign vulnerability ID reaches the caller as the validator's error and no link
     * changes.
     *
     * Bigger picture:
     * A risk must never cite a vulnerability another organization owns or one that is gone.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replaceVulnerabilities_unknownVulnerability_passesTheValidatorErrorOnAndChangesNothing() {
        Vulnerability linked = Vulnerability.builder().id(UUID.randomUUID()).build();
        risk.getVulnerabilities().add(linked);
        UUID unknown = UUID.randomUUID();
        when(riskValidator.ensureVulnerabilitiesExist(organizationId, List.of(unknown)))
                .thenThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_VULNERABILITY_NOT_FOUND, Map.of()));

        assertThatThrownBy(() -> helper.replaceVulnerabilities(organizationId, risk, List.of(unknown)))
                .isInstanceOf(ValidationException.class);

        assertThat(risk.getVulnerabilities()).containsExactly(linked);
    }
}
