package com.korur.oba.apps.kazan.compliance.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

// 2. Third-party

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
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkSetReplacer;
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
@DisplayName("Linking a risk to its assets, requirements and vulnerabilities")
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

    // The real link set rule, so a replace changes the sets the tests read back.
    @Spy
    private ComplianceLinkSetReplacer linkSetReplacer = new ComplianceLinkSetReplacer();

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
     * Pins how a risk write replaces the assets the risk is a scenario on.
     *
     * Bigger picture:
     * A risk is a scenario on exactly the assets the admin picked, and the create and the update both link them
     * through this replace.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Replacing the assets a risk is a scenario on")
    class ReplaceAssets {

        /**
         * Purpose:
         * Checks that an asset replace drops the unwanted asset, keeps the wanted one matched by ID, adds the new one
         * and returns the linked assets with both counts.
         *
         * Bigger picture:
         * A risk is a scenario on exactly the assets the admin picked, and a kept link must not be rewritten.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("The risk then covers exactly the picked assets, keeping a link it already had, and both counts are reported")
        void unwantedAssetDroppedAndNewOneAdded_keepsTheStayingLinkAndCountsBoth() {
            // Arrange
            // The risk covers one asset the admin drops and one the admin keeps.
            ComplianceAsset dropped = anAsset();
            ComplianceAsset kept = anAsset();
            risk.getAssets().add(dropped);
            risk.getAssets().add(kept);
            // The admin asks for the kept one and a new one, and both are assets of the organization.
            ComplianceAsset keptAsRead = ComplianceAsset.builder().id(kept.getId()).build();
            ComplianceAsset added = anAsset();
            List<UUID> requestedAssets = List.of(kept.getId(), added.getId());
            when(assetValidator.ensureAssetsExist(organizationId, requestedAssets))
                    .thenReturn(List.of(keptAsRead, added));

            // Act: the admin saves the risk with the new asset list.
            ComplianceLinkReplacementInternal<ComplianceAsset> assetChange = helper.replaceAssets(organizationId, risk,
                    requestedAssets);

            // Assert: one link was added and one removed, and the risk covers the kept and the new asset.
            assertThat(assetChange.linked()).containsExactly(keptAsRead, added);
            assertThat(assetChange.added()).isEqualTo(1);
            assertThat(assetChange.removed()).isEqualTo(1);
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A new risk without links gets every requested asset and no removal is counted")
        void newRisk_linksEveryAsset() {
            // Arrange
            // A new risk has no links, and the admin picks two assets of the organization.
            ComplianceRisk newRisk = ComplianceRisk.builder().build();
            ComplianceAsset first = anAsset();
            ComplianceAsset second = anAsset();
            List<UUID> requestedAssets = List.of(first.getId(), second.getId());
            when(assetValidator.ensureAssetsExist(organizationId, requestedAssets)).thenReturn(List.of(first, second));

            // Act: the admin creates the risk with the two assets.
            ComplianceLinkReplacementInternal<ComplianceAsset> assetChange = helper.replaceAssets(organizationId,
                    newRisk, requestedAssets);

            // Assert: both links were added, none removed, and the risk covers both assets.
            assertThat(assetChange.added()).isEqualTo(2);
            assertThat(assetChange.removed()).isZero();
            assertThat(newRisk.getAssets()).containsExactlyInAnyOrder(first, second);
        }

        /**
         * Purpose:
         * Checks that a foreign asset ID reaches the caller as the validator's error and no link changes.
         *
         * Bigger picture:
         * A risk must never point at another organization's asset, and a refused replace must leave the links as they
         * were.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A list with another organization's asset is refused with the check's error and changes no link")
        void foreignAsset_isRefusedAndChangesNoLink() {
            // Arrange
            // The risk covers one asset.
            ComplianceAsset linked = anAsset();
            risk.getAssets().add(linked);
            // The check refuses the requested asset as foreign.
            List<UUID> requestedAssets = List.of(UUID.randomUUID());
            ValidationException refusal = new ValidationException(
                    ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_FOUND, Map.of());
            when(assetValidator.ensureAssetsExist(organizationId, requestedAssets)).thenThrow(refusal);

            // Act and Assert: the save fails with the check's own error.
            assertThatThrownBy(() -> helper.replaceAssets(organizationId, risk, requestedAssets))
                    .isInstanceOf(ValidationException.class)
                    .isSameAs(refusal);

            // Assert: the risk still covers the asset it had.
            assertThat(risk.getAssets()).containsExactly(linked);
        }
    }

    /**
     * Purpose:
     * Pins how a risk write replaces the requirements the risk derives controls for.
     *
     * Bigger picture:
     * The request carries the full requirement set of the risk over every framework, so the list is a full replace and
     * never a delta.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Replacing the requirements a risk is linked to")
    class ReplaceRequirements {

        /**
         * Purpose:
         * Checks that a requirement replace makes the links exactly the requested set across every framework: a link
         * left out is removed whatever its framework, a kept one stays and a new one is added, with both counts.
         *
         * Bigger picture:
         * A requirement missing from the request must stop deriving controls for the risk, in any framework.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("The risk then links exactly the requested requirements, whatever their framework, and both counts are reported")
        void requestedSetAcrossFrameworks_becomesExactlyTheLinks() {
            // Arrange
            // The risk links an ISO requirement the admin drops and a NIS2 requirement the admin keeps.
            UUID iso = UUID.randomUUID();
            UUID nis2 = UUID.randomUUID();
            ComplianceRequirement oldIso = aRequirementOf(iso);
            ComplianceRequirement keptNis2 = aRequirementOf(nis2);
            risk.getRequirements().add(oldIso);
            risk.getRequirements().add(keptNis2);
            // The admin asks for the kept NIS2 requirement and a new ISO one.
            ComplianceRequirement newIso = aRequirementOf(iso);
            List<UUID> requestedRequirements = List.of(keptNis2.getId(), newIso.getId());
            when(riskValidator.ensureRequirementsExist(requestedRequirements, riskId, organizationId))
                    .thenReturn(List.of(keptNis2, newIso));

            // Act: the admin saves the risk with the new requirement list.
            ComplianceLinkReplacementInternal<ComplianceRequirement> requirementChange = helper.replaceRequirements(
                    organizationId, risk, requestedRequirements);

            // Assert: one link was added and one removed, and the risk links the kept and the new requirement.
            assertThat(requirementChange.linked()).containsExactly(keptNis2, newIso);
            assertThat(requirementChange.added()).isEqualTo(1);
            assertThat(requirementChange.removed()).isEqualTo(1);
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
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An empty list unlinks every requirement of every framework")
        void emptyList_unlinksEveryRequirement() {
            // Arrange
            // The risk links requirements of two frameworks, and the requested list is empty.
            risk.getRequirements().add(aRequirementOf(UUID.randomUUID()));
            risk.getRequirements().add(aRequirementOf(UUID.randomUUID()));
            when(riskValidator.ensureRequirementsExist(List.of(), riskId, organizationId)).thenReturn(List.of());

            // Act: the admin saves the risk with no requirement.
            ComplianceLinkReplacementInternal<ComplianceRequirement> requirementChange = helper.replaceRequirements(
                    organizationId, risk, List.of());

            // Assert: nothing was added, both links were removed and the risk links no requirement.
            assertThat(requirementChange.added()).isZero();
            assertThat(requirementChange.removed()).isEqualTo(2);
            assertThat(risk.getRequirements()).isEmpty();
        }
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

    /**
     * Purpose:
     * Builds an asset with its own ID.
     *
     * Bigger picture:
     * The helper matches links by ID only, so an ID is all an asset needs here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @return the asset
     */
    private static ComplianceAsset anAsset() {
        return ComplianceAsset.builder().id(UUID.randomUUID()).build();
    }

    /**
     * Purpose:
     * Builds a requirement of the given framework with its own ID.
     *
     * Bigger picture:
     * Requirement links span frameworks, so each requirement names the framework it belongs to.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param frameworkId the framework the requirement belongs to
     * @return the requirement
     */
    private static ComplianceRequirement aRequirementOf(UUID frameworkId) {
        return ComplianceRequirement.builder().id(UUID.randomUUID()).frameworkId(frameworkId).build();
    }
}
