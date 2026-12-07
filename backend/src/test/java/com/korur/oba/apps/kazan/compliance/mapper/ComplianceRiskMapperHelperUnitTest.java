package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
import com.korur.oba.apps.kazan.compliance.constant.ComplianceRiskConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceRiskLinkValidator;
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
 * The risk create and the risk update rely on this helper to keep the links
 * that stay, to replace the requirement links of every framework, to pass every validator
 * refusal on unchanged, and to report how many links it added and removed, which the services log for the audit trail.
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

    // Loads the requested vulnerabilities and refuses unknown, deleted or foreign IDs.
    @Mock
    private ComplianceRiskLinkValidator riskLinkValidator;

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
     * Pins how a risk update replaces the vulnerabilities the risk cites.
     *
     * Bigger picture:
     * A vulnerability is what makes a risk scenario possible, so the links must follow what the admin chose, and a
     * refused list must leave the risk as it was.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Replacing the vulnerabilities a risk cites")
    class ReplaceVulnerabilities {

        /**
         * Purpose:
         * Pins that the links end up exactly the checked vulnerabilities, with both counts.
         *
         * Bigger picture:
         * A kept link is matched by ID and stays, so its join row is not rewritten.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("The risk then cites exactly the checked vulnerabilities, keeping a link it already had")
        void checkedVulnerabilities_becomeTheLinksAndKeepAnExistingOne() {
            // Arrange
            // The risk cites one vulnerability the admin drops and one the admin keeps.
            Vulnerability dropped = aVulnerability();
            Vulnerability kept = aVulnerability();
            risk.getVulnerabilities().add(dropped);
            risk.getVulnerabilities().add(kept);
            // The admin asks for the kept one and a new one, and both are live vulnerabilities of the organization.
            Vulnerability keptAsRead = Vulnerability.builder().id(kept.getId()).build();
            Vulnerability added = aVulnerability();
            List<UUID> requestedVulnerabilities = List.of(kept.getId(), added.getId());
            when(riskLinkValidator.ensureVulnerabilitiesExist(organizationId, requestedVulnerabilities))
                    .thenReturn(List.of(keptAsRead, added));

            // Act: the admin saves the risk with the new vulnerability list.
            ComplianceLinkReplacementInternal<Vulnerability> vulnerabilityChange = helper.replaceVulnerabilities(
                    organizationId, risk, requestedVulnerabilities);

            // Assert: one link was added and one removed, and the risk cites the kept and the new vulnerability.
            assertThat(vulnerabilityChange.linked()).containsExactly(keptAsRead, added);
            assertThat(vulnerabilityChange.added()).isEqualTo(1);
            assertThat(vulnerabilityChange.removed()).isEqualTo(1);
            assertThat(risk.getVulnerabilities()).containsExactlyInAnyOrder(kept, added);
        }

        /**
         * Purpose:
         * Pins that an empty list unlinks every vulnerability.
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
        @DisplayName("An empty list unlinks every vulnerability the risk cited")
        void emptyList_unlinksEveryVulnerability() {
            // Arrange
            // The risk cites one vulnerability, and the checked list is empty.
            risk.getVulnerabilities().add(aVulnerability());
            when(riskLinkValidator.ensureVulnerabilitiesExist(organizationId, List.of())).thenReturn(List.of());

            // Act: the admin saves the risk with no vulnerability.
            ComplianceLinkReplacementInternal<Vulnerability> vulnerabilityChange = helper.replaceVulnerabilities(
                    organizationId, risk, List.of());

            // Assert: the one link was removed and the risk cites nothing.
            assertThat(vulnerabilityChange.linked()).isEmpty();
            assertThat(vulnerabilityChange.removed()).isEqualTo(1);
            assertThat(risk.getVulnerabilities()).isEmpty();
        }

        /**
         * Purpose:
         * Pins that a refusal of the check passes on unchanged and leaves the links as they were.
         *
         * Bigger picture:
         * A risk must never cite a vulnerability another organization owns or one that is gone, and a refused save
         * must not change half of the links.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A list with an unknown vulnerability is refused with the check's error and changes no link")
        void unknownVulnerability_isRefusedAndChangesNoLink() {
            // Arrange
            // The risk cites one vulnerability.
            Vulnerability linked = aVulnerability();
            risk.getVulnerabilities().add(linked);
            // The check refuses the requested vulnerability as unknown.
            List<UUID> requestedVulnerabilities = List.of(UUID.randomUUID());
            ValidationException refusal = new ValidationException(
                    ExceptionDomainKazanError.VAL_COMPLIANCE_RISK_VULNERABILITY_NOT_FOUND,
                    Map.of(ComplianceRiskConstant.FIELD_VULNERABILITY_IDS, requestedVulnerabilities));
            when(riskLinkValidator.ensureVulnerabilitiesExist(organizationId, requestedVulnerabilities))
                    .thenThrow(refusal);

            // Act and Assert: the save fails with the check's own error.
            assertThatThrownBy(() -> helper.replaceVulnerabilities(organizationId, risk, requestedVulnerabilities))
                    .isSameAs(refusal);

            // Assert: the risk still cites the vulnerability it had.
            assertThat(risk.getVulnerabilities()).containsExactly(linked);
        }
    }

    /**
     * Purpose:
     * Builds a vulnerability with its own ID.
     *
     * Bigger picture:
     * The helper matches links by ID only, so an ID is all a vulnerability needs here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @return the vulnerability
     */
    private static Vulnerability aVulnerability() {
        return Vulnerability.builder().id(UUID.randomUUID()).build();
    }
}
