package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetDiscoveryStatus;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceAssetSource;

/**
 * Purpose:
 * Pins which assets belong to the asset inventory: every hand-made asset, and a find only while it is reviewed as
 * IN_SCOPE.
 *
 * Bigger picture:
 * Only an inventory asset may carry a risk, a control or parts, so a find that waits for review, was linked or was
 * ignored must never pass, even when it kept a key from an earlier review.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-07
 */
class ComplianceAssetInventoryRuleUnitTest {

    // The rule has no dependencies, so the test builds it directly.
    private final ComplianceAssetInventoryRule inventoryRule = new ComplianceAssetInventoryRule();

    @Nested
    @DisplayName("Telling whether an asset belongs to the inventory")
    class IsInTheInventory {

        @Test
        @DisplayName("An asset made by hand belongs to the inventory")
        void handMadeAsset_isInTheInventory() {
            // Arrange: an asset an admin entered by hand.
            ComplianceAsset handMadeAsset = ComplianceAsset.builder().source(ComplianceAssetSource.MANUAL).build();

            // Act: the rule is asked about the asset.
            boolean inTheInventory = inventoryRule.isInTheInventory(handMadeAsset);

            // Assert: the asset belongs to the inventory.
            assertThat(inTheInventory).isTrue();
        }

        @Test
        @DisplayName("A find reviewed as in scope belongs to the inventory")
        void findReviewedInScope_isInTheInventory() {
            // Arrange: a find of a sync that a reviewer put in scope.
            ComplianceAsset inScopeFind = aFind(ComplianceAssetDiscoveryStatus.IN_SCOPE);

            // Act: the rule is asked about the find.
            boolean inTheInventory = inventoryRule.isInTheInventory(inScopeFind);

            // Assert: the find belongs to the inventory.
            assertThat(inTheInventory).isTrue();
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(value = ComplianceAssetDiscoveryStatus.class, names = {"NEW", "LINKED", "IGNORED"})
        @DisplayName("A find that waits for review, was linked or was ignored stays out, even with a key it kept")
        void findNotInScope_staysOutOfTheInventory(ComplianceAssetDiscoveryStatus status) {
            // Arrange: a find with a key from an earlier review, now in another review state.
            ComplianceAsset find = aFind(status);
            find.setKey("KAST-07");

            // Act: the rule is asked about the find.
            boolean inTheInventory = inventoryRule.isInTheInventory(find);

            // Assert: the review state decides, so the find stays out of the inventory.
            assertThat(inTheInventory).isFalse();
        }
    }

    /**
     * Purpose:
     * Builds a find of an Azure sync in the given review state.
     *
     * Bigger picture:
     * Only the source and the review state decide, so the find carries nothing else.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param status the review state of the find
     * @return the find
     */
    private static ComplianceAsset aFind(ComplianceAssetDiscoveryStatus status) {
        return ComplianceAsset.builder().source(ComplianceAssetSource.AZURE).discoveryStatus(status).build();
    }
}
