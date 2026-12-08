package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceAsset;

/**
 * Purpose:
 * Pins how {@link ComplianceLinkSetReplacer} makes a link set hold exactly the wanted entities: unwanted links are
 * removed, missing ones are added in the wanted order, a kept link stays as it is, and both changes are counted.
 *
 * Bigger picture:
 * The control, risk and evidence mapper helpers replace every link set through this rule, so a kept link must stay the
 * same instance (Hibernate then leaves its join row alone) and the counts must match what changed, since the writes
 * log them for the audit trail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-07
 */
@DisplayName("Replacing the links of a compliance item with the wanted set")
class ComplianceLinkSetReplacerUnitTest {

    // The replacer has no dependencies, so the test builds it directly.
    private final ComplianceLinkSetReplacer replacer = new ComplianceLinkSetReplacer();

    /**
     * Purpose:
     * Pins how a link set is changed into exactly the wanted entities, matched by ID.
     *
     * Bigger picture:
     * An edit sends the full set of links an item must have, so the replace removes, adds and keeps links to match it.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Making a link set hold exactly the wanted entities")
    class Replace {

        /**
         * Purpose:
         * Checks that every link whose ID is not wanted is removed and each removal is counted.
         *
         * Bigger picture:
         * A link the admin dropped must lose its join row, and the log line must say how many were dropped.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("Links that are no longer wanted are removed and each removal is counted")
        void unwantedLinks_areRemovedAndCounted() {
            // Arrange
            // The item links two assets the admin drops and one the admin keeps.
            ComplianceAsset firstDropped = anAsset();
            ComplianceAsset secondDropped = anAsset();
            ComplianceAsset kept = anAsset();
            Set<ComplianceAsset> currentLinks = new LinkedHashSet<>(List.of(firstDropped, kept, secondDropped));
            // The wanted list holds only the kept asset.
            List<ComplianceAsset> wanted = List.of(kept);

            // Act: the item's asset links are replaced with the wanted list.
            ComplianceLinkReplacementInternal<ComplianceAsset> assetChange = replacer.replace(currentLinks, wanted,
                    ComplianceAsset::getId);

            // Assert: both dropped links were removed and counted, nothing was added, and the kept asset is linked.
            assertThat(assetChange.removed()).isEqualTo(2);
            assertThat(assetChange.added()).isZero();
            assertThat(currentLinks).containsExactly(kept);
        }

        /**
         * Purpose:
         * Checks that every wanted entity not yet linked is added in the wanted order and each addition is counted.
         *
         * Bigger picture:
         * The validator returns the wanted entities in request order, and the links of an ordered set must follow it.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("Wanted entities that are not linked yet are added in the wanted order and each addition is counted")
        void missingLinks_areAddedInWantedOrderAndCounted() {
            // Arrange
            // The item has no links yet.
            Set<ComplianceAsset> currentLinks = new LinkedHashSet<>();
            // The admin wants two assets, the second one created listed first.
            ComplianceAsset first = anAsset();
            ComplianceAsset second = anAsset();
            List<ComplianceAsset> wanted = List.of(second, first);

            // Act: the item's asset links are replaced with the wanted list.
            ComplianceLinkReplacementInternal<ComplianceAsset> assetChange = replacer.replace(currentLinks, wanted,
                    ComplianceAsset::getId);

            // Assert: both links were added and counted in the wanted order, and nothing was removed.
            assertThat(assetChange.added()).isEqualTo(2);
            assertThat(assetChange.removed()).isZero();
            assertThat(assetChange.linked()).containsExactly(second, first);
            assertThat(currentLinks).containsExactly(second, first);
        }

        /**
         * Purpose:
         * Checks that a link whose ID is wanted stays the same instance, even when the wanted entity is another
         * instance of the same row, and that it counts neither as added nor as removed.
         *
         * Bigger picture:
         * Swapping a kept link for another instance would make Hibernate delete and rewrite its join row, and the log
         * line would report a change the admin did not make.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A link that stays wanted keeps its own instance and counts neither as added nor as removed")
        void keptLink_staysTheSameInstanceAndIsNotCounted() {
            // Arrange
            // The item links one asset.
            ComplianceAsset kept = anAsset();
            Set<ComplianceAsset> currentLinks = new LinkedHashSet<>(List.of(kept));
            // The validator read the same asset again as another instance with the same ID.
            ComplianceAsset keptAsRead = ComplianceAsset.builder().build();
            keptAsRead.setId(kept.getId());
            List<ComplianceAsset> wanted = List.of(keptAsRead);

            // Act: the item's asset links are replaced with the wanted list.
            ComplianceLinkReplacementInternal<ComplianceAsset> assetChange = replacer.replace(currentLinks, wanted,
                    ComplianceAsset::getId);

            // Assert: nothing was counted, and the set still holds the original instance only.
            assertThat(assetChange.added()).isZero();
            assertThat(assetChange.removed()).isZero();
            assertThat(currentLinks).hasSize(1);
            assertThat(currentLinks.iterator().next()).isSameAs(kept);
        }

        /**
         * Purpose:
         * Checks that an empty wanted list unlinks every entity and counts each removal.
         *
         * Bigger picture:
         * An empty list is the explicit way to unlink all, since an edit sends the full set and never a delta.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-07
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An empty wanted list unlinks every entity and counts each removal")
        void emptyWantedList_unlinksAll() {
            // Arrange: the item links two assets, and the wanted list is empty.
            Set<ComplianceAsset> currentLinks = new LinkedHashSet<>(List.of(anAsset(), anAsset()));

            // Act: the item's asset links are replaced with the empty list.
            ComplianceLinkReplacementInternal<ComplianceAsset> assetChange = replacer.replace(currentLinks, List.of(),
                    ComplianceAsset::getId);

            // Assert: both links were removed and counted, nothing was added, and the item links nothing.
            assertThat(assetChange.removed()).isEqualTo(2);
            assertThat(assetChange.added()).isZero();
            assertThat(assetChange.linked()).isEmpty();
            assertThat(currentLinks).isEmpty();
        }
    }

    /**
     * Purpose:
     * Builds an asset with its own ID.
     *
     * Bigger picture:
     * The replacer matches links by ID only, so an ID is all an asset needs here.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @return the asset
     */
    private static ComplianceAsset anAsset() {
        ComplianceAsset asset = ComplianceAsset.builder().build();
        asset.setId(UUID.randomUUID());
        return asset;
    }
}
