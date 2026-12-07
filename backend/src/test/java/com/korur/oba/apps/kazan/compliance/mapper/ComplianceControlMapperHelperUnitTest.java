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
 * @updated 2026-12-06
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
        dropped = requirement(iso);
        kept = requirement(iso);
        added = requirement(iso);
        otherFramework = requirement(other);
        control = ComplianceControl.builder().id(controlId).organizationId(organizationId).build();
        control.getRequirements().add(dropped);
        control.getRequirements().add(kept);
        control.getRequirements().add(otherFramework);
    }

    /**
     * Purpose:
     * Checks that duplicate IDs reach the validator once, in request order, with the
     * control's ID and organization.
     *
     * Bigger picture:
     * A client that sends an ID twice must link it once, not fail the size check of the validator.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void resolveRequirements_collapsesDuplicateIds() {
        Set<UUID> wanted = new LinkedHashSet<>(List.of(kept.getId(), added.getId()));
        when(frameworkValidator.ensureRequirementsExist(wanted, controlId, organizationId))
                .thenReturn(List.of(kept, added));

        List<ComplianceRequirement> result = helper.resolveRequirements(control,
                List.of(kept.getId(), added.getId(), kept.getId()));

        assertThat(result).containsExactly(kept, added);
    }

    /**
     * Purpose:
     * Checks that a refused ID reaches the caller as the validator's error.
     *
     * Bigger picture:
     * The client marks the offending IDs from this error, so the helper must not swallow it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void resolveRequirements_passesTheValidatorErrorOn() {
        UUID unknown = UUID.randomUUID();
        when(frameworkValidator.ensureRequirementsExist(Set.of(unknown), controlId, organizationId))
                .thenThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_REQUIREMENT_NOT_FOUND,
                        Map.of("requirementIds", List.of(unknown))));

        assertThatThrownBy(() -> helper.resolveRequirements(control, List.of(unknown)))
                .isInstanceOf(ValidationException.class);
    }

    /**
     * Purpose:
     * Checks that a replace removes every unwanted link, of any framework, and adds the
     * missing ones.
     *
     * Bigger picture:
     * The requested IDs are the control's full set, so a link of another framework that is
     * not in the set goes as well.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replaceRequirements_replacesTheLinksOfEveryFramework() {
        helper.replaceRequirements(control, List.of(kept, added));

        assertThat(control.getRequirements()).containsExactlyInAnyOrder(kept, added);
    }

    /**
     * Purpose:
     * Checks that a wanted link of another framework stays next to the wanted links of the first.
     *
     * Bigger picture:
     * One control serves requirements of several frameworks; the full set carries all of them.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replaceRequirements_keepsWantedLinksOfEveryFramework() {
        helper.replaceRequirements(control, List.of(kept, otherFramework, added));

        assertThat(control.getRequirements()).containsExactlyInAnyOrder(kept, otherFramework, added);
    }

    /**
     * Purpose:
     * Checks that an empty wanted list removes every link of the control.
     *
     * Bigger picture:
     * Unlinking all is a valid edit, sent as an empty list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replaceRequirements_emptyListUnlinksAll() {
        helper.replaceRequirements(control, List.of());

        assertThat(control.getRequirements()).isEmpty();
    }

    /**
     * Purpose:
     * Checks that a requirement already linked is matched by ID, so the linked instance
     * stays and is not added again.
     *
     * Bigger picture:
     * A requirement loaded again for the request is a separate instance of a linked one;
     * keeping the linked instance leaves its join row untouched.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replaceRequirements_matchesKeptLinksById() {
        ComplianceRequirement keptCopy = ComplianceRequirement.builder().id(kept.getId()).frameworkId(iso.getId())
                .build();
        ComplianceRequirement droppedCopy = ComplianceRequirement.builder().id(dropped.getId())
                .frameworkId(iso.getId()).build();

        helper.replaceRequirements(control, List.of(keptCopy, droppedCopy, added, otherFramework));

        assertThat(control.getRequirements()).hasSize(4);
        assertThat(control.getRequirements()).containsExactlyInAnyOrder(dropped, kept, added, otherFramework);
    }

    /**
     * Purpose:
     * Checks that an asset replace drops the unwanted asset, keeps the wanted one matched by ID, adds the new one and
     * returns the linked assets with both counts.
     *
     * Bigger picture:
     * The control asset endpoint answers with the linked assets and logs the counts, and a kept link must not be
     * rewritten.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replaceAssets_swapsTheAssetsAndCountsBoth() {
        ComplianceAsset droppedAsset = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        ComplianceAsset keptAsset = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        ComplianceAsset keptCopy = ComplianceAsset.builder().id(keptAsset.getId()).build();
        ComplianceAsset addedAsset = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        control.getAssets().add(droppedAsset);
        control.getAssets().add(keptAsset);
        when(assetValidator.ensureAssetsExist(organizationId, List.of(keptAsset.getId(), addedAsset.getId())))
                .thenReturn(List.of(keptCopy, addedAsset));

        ComplianceLinkReplacementInternal<ComplianceAsset> change = helper.replaceAssets(organizationId, control,
                List.of(keptAsset.getId(), addedAsset.getId()));

        assertThat(change.linked()).containsExactly(keptCopy, addedAsset);
        assertThat(change.added()).isEqualTo(1);
        assertThat(change.removed()).isEqualTo(1);
        assertThat(control.getAssets()).containsExactlyInAnyOrder(keptAsset, addedAsset);
    }

    /**
     * Purpose:
     * Checks that a foreign asset ID reaches the caller as the validator's error and no link changes.
     *
     * Bigger picture:
     * A control must never protect another organization's asset, and a refused replace must leave the links as they
     * were.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void replaceAssets_foreignAsset_passesTheValidatorErrorOnAndChangesNothing() {
        ComplianceAsset linked = ComplianceAsset.builder().id(UUID.randomUUID()).build();
        control.getAssets().add(linked);
        UUID foreign = UUID.randomUUID();
        when(assetValidator.ensureAssetsExist(organizationId, List.of(foreign)))
                .thenThrow(new ValidationException(ExceptionDomainKazanError.VAL_COMPLIANCE_ASSET_NOT_FOUND, Map.of()));

        assertThatThrownBy(() -> helper.replaceAssets(organizationId, control, List.of(foreign)))
                .isInstanceOf(ValidationException.class);

        assertThat(control.getAssets()).containsExactly(linked);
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
    private static ComplianceRequirement requirement(ComplianceFramework framework) {
        return ComplianceRequirement.builder().id(UUID.randomUUID()).frameworkId(framework.getId()).build();
    }
}
