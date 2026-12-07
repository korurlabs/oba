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

// 3. Java SDK
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceFramework;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRequirement;
import com.korur.oba.apps.kazan.compliance.helper.ComplianceLinkSetReplacer;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceAssetValidator;
import com.korur.oba.apps.kazan.compliance.validator.ComplianceFrameworkValidator;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ValidationException;

/**
 * Purpose:
 * Pins how {@link ComplianceControlMapperHelper} resolves requirement IDs and replaces a
 * control's links with the full requested set.
 *
 * Bigger picture:
 * The control update relies on this helper to collapse duplicate IDs, to treat the IDs
 * as the control's links over every framework, and to leave kept links as they are so
 * their join rows are not rewritten.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@ExtendWith(MockitoExtension.class)
class ComplianceControlMapperHelperUnitTest {

    // The organization that owns the control.
    private final UUID organizationId = UUID.randomUUID();

    // The control whose links change.
    private final UUID controlId = UUID.randomUUID();

    // The first framework of the control's links.
    private final ComplianceFramework iso = ComplianceFramework.builder().id(UUID.randomUUID())
            .key("ISO27001:2022").build();

    // A second framework, whose links the full set replaces too.
    private final ComplianceFramework other = ComplianceFramework.builder().id(UUID.randomUUID()).key("T-1").build();

    // Loads the requested requirements and refuses unknown IDs.
    @Mock
    private ComplianceFrameworkValidator frameworkValidator;

    // Loads the requested assets and refuses foreign IDs.
    @Mock
    private ComplianceAssetValidator assetValidator;

    // The helper under test, over the mocked validators.
    // The real link set rule, so a replace changes the sets the tests read back.
    @Spy
    private ComplianceLinkSetReplacer linkSetReplacer = new ComplianceLinkSetReplacer();

    @InjectMocks
    private ComplianceControlMapperHelper helper;

    // Linked before and not wanted: must be removed.
    private ComplianceRequirement dropped;

    // Linked before and wanted: must stay.
    private ComplianceRequirement kept;

    // Not linked before and wanted: must be added.
    private ComplianceRequirement added;

    // Linked through the other framework: kept or removed like any other link.
    private ComplianceRequirement otherFramework;

    // The control, linked to dropped, kept and otherFramework before each test.
    private ComplianceControl control;

    /**
     * Purpose:
     * Builds the requirements and a control linked to dropped, kept and otherFramework.
     *
     * Bigger picture:
     * Gives every test the same starting links, so each one shows only what the helper changes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @BeforeEach
    void setUp() {
        dropped = aRequirementOf(iso);
        kept = aRequirementOf(iso);
        added = aRequirementOf(iso);
        otherFramework = aRequirementOf(other);
        control = ComplianceControl.builder().id(controlId).organizationId(organizationId).build();
        control.getRequirements().add(dropped);
        control.getRequirements().add(kept);
        control.getRequirements().add(otherFramework);
    }

    @Nested
    @DisplayName("Resolving the requirement IDs a control update asks for")
    class ResolveRequirements {

        @Test
        @DisplayName("An ID sent twice is linked once: the validator gets each ID once, in request order, with the control and organization")
        void duplicateIds_reachTheValidatorOnceInRequestOrder() {
            // Arrange
            // The validator knows the two distinct requirements the client asks for.
            Set<UUID> wantedIds = new LinkedHashSet<>(List.of(kept.getId(), added.getId()));
            when(frameworkValidator.ensureRequirementsExist(wantedIds, controlId, organizationId))
                    .thenReturn(List.of(kept, added));

            // Act: the client asks for the kept requirement twice and the added one once.
            List<ComplianceRequirement> requirementsToLink = helper.resolveRequirements(control,
                    List.of(kept.getId(), added.getId(), kept.getId()));

            // Assert: each requirement is resolved once, in request order.
            assertThat(requirementsToLink).containsExactly(kept, added);
        }

        @Test
        @DisplayName("An ID the validator refuses reaches the caller as the validator's error, so the client can mark the offending IDs")
        void unknownId_passesTheValidatorErrorOn() {
            // Arrange
            // The validator refuses the unknown requirement ID.
            UUID unknownId = UUID.randomUUID();
            when(frameworkValidator.ensureRequirementsExist(Set.of(unknownId), controlId, organizationId))
                    .thenThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_REQUIREMENT_NOT_FOUND,
                            Map.of("requirementIds", List.of(unknownId))));

            // Act: the client asks for the unknown requirement.
            // Assert: the validation error is not swallowed.
            assertThatThrownBy(() -> helper.resolveRequirements(control, List.of(unknownId)))
                    .isInstanceOf(ValidationException.class);
        }
    }

    @Nested
    @DisplayName("Replacing a control's requirement links with the full requested set")
    class ReplaceRequirements {

        @Test
        @DisplayName("Every unwanted link, of any framework, is removed and the missing ones are added")
        void unwantedLinks_areRemovedAndMissingOnesAdded() {
            // Arrange
            // The control is linked to dropped, kept and otherFramework (see setUp).

            // Act: the full requested set is kept and added only.
            helper.replaceRequirements(control, List.of(kept, added));

            // Assert: the dropped link and the other framework's link are gone, the added one is in.
            assertThat(control.getRequirements()).containsExactlyInAnyOrder(kept, added);
        }

        @Test
        @DisplayName("A wanted link of another framework stays next to the wanted links of the first framework")
        void wantedLinkOfAnotherFramework_staysLinked() {
            // Arrange
            // The control is linked to dropped, kept and otherFramework (see setUp).

            // Act: the full requested set carries requirements of both frameworks.
            helper.replaceRequirements(control, List.of(kept, otherFramework, added));

            // Assert: all three wanted links are present and the dropped one is gone.
            assertThat(control.getRequirements()).containsExactlyInAnyOrder(kept, otherFramework, added);
        }

        @Test
        @DisplayName("An empty requested set unlinks every requirement of the control")
        void emptySet_unlinksEveryRequirement() {
            // Arrange
            // The control is linked to dropped, kept and otherFramework (see setUp).

            // Act: the client sends an empty list.
            helper.replaceRequirements(control, List.of());

            // Assert: the control has no links left.
            assertThat(control.getRequirements()).isEmpty();
        }

        @Test
        @DisplayName("A requirement already linked is matched by ID, so the linked instance stays and its join row is not rewritten")
        void requirementAlreadyLinked_isMatchedByIdAndKeepsTheLinkedInstance() {
            // Arrange
            // The request reloaded the kept and dropped requirements as separate instances with the same IDs.
            ComplianceRequirement keptCopy = ComplianceRequirement.builder().id(kept.getId()).frameworkId(iso.getId())
                    .build();
            ComplianceRequirement droppedCopy = ComplianceRequirement.builder().id(dropped.getId())
                    .frameworkId(iso.getId()).build();

            // Act: the full requested set holds the copies, the added requirement and the other framework's one.
            helper.replaceRequirements(control, List.of(keptCopy, droppedCopy, added, otherFramework));

            // Assert: the originally linked instances stay, nothing is linked twice, and the added one is in.
            assertThat(control.getRequirements()).hasSize(4);
            assertThat(control.getRequirements()).containsExactlyInAnyOrder(dropped, kept, added, otherFramework);
        }
    }

    @Nested
    @DisplayName("Replacing the assets a control protects with the full requested set")
    class ReplaceAssets {

        @Test
        @DisplayName("An unwanted asset is dropped, a wanted one is kept as linked, a new one is added, and both counts are reported")
        void keptDroppedAndNewAssets_swapsTheAssetsAndCountsBoth() {
            // Arrange
            // The control protects an asset that is no longer wanted and one that stays.
            ComplianceAsset droppedAsset = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            ComplianceAsset keptAsset = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            control.getAssets().add(droppedAsset);
            control.getAssets().add(keptAsset);
            // The check reloads the kept asset as a separate instance with the same ID, and knows the new asset.
            ComplianceAsset keptCopy = ComplianceAsset.builder().id(keptAsset.getId()).build();
            ComplianceAsset addedAsset = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            when(assetValidator.ensureAssetsExist(organizationId, List.of(keptAsset.getId(), addedAsset.getId())))
                    .thenReturn(List.of(keptCopy, addedAsset));

            // Act: the client asks for the kept asset and the new one.
            ComplianceLinkReplacementInternal<ComplianceAsset> assetChange = helper.replaceAssets(organizationId,
                    control, List.of(keptAsset.getId(), addedAsset.getId()));

            // Assert
            // The answer lists the requested assets in request order.
            assertThat(assetChange.linked()).containsExactly(keptCopy, addedAsset);
            // One asset was added and one removed.
            assertThat(assetChange.added()).isEqualTo(1);
            assertThat(assetChange.removed()).isEqualTo(1);
            // The kept link stays the originally linked instance, so its join row is not rewritten.
            assertThat(control.getAssets()).containsExactlyInAnyOrder(keptAsset, addedAsset);
        }

        @Test
        @DisplayName("A list with another organization's asset is refused with the check's error and changes no link")
        void foreignAsset_isRefusedAndChangesNoLink() {
            // Arrange
            // The control protects one asset.
            ComplianceAsset linked = ComplianceAsset.builder().id(UUID.randomUUID()).build();
            control.getAssets().add(linked);
            // The check refuses the requested asset as foreign.
            UUID foreign = UUID.randomUUID();
            when(assetValidator.ensureAssetsExist(organizationId, List.of(foreign)))
                    .thenThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_FOUND,
                            Map.of()));

            // Act and Assert: the save fails with the check's error.
            assertThatThrownBy(() -> helper.replaceAssets(organizationId, control, List.of(foreign)))
                    .isInstanceOf(ValidationException.class);

            // Assert: the control still protects the asset it had.
            assertThat(control.getAssets()).containsExactly(linked);
        }
    }

    /**
     * Purpose:
     * Builds a requirement of the given framework.
     *
     * Bigger picture:
     * Links span frameworks, so each requirement names the framework it belongs to.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param framework the framework the requirement belongs to
     * @return a requirement with an ID and its framework
     */
    private static ComplianceRequirement aRequirementOf(ComplianceFramework framework) {
        return ComplianceRequirement.builder().id(UUID.randomUUID()).frameworkId(framework.getId()).build();
    }
}
