package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 2. Third-party

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Pins how link rows are grouped by item: values keep their order within a key, keys stay apart, and a key without
 * values gives a fresh empty list.
 *
 * Bigger picture:
 * The asset, risk and evidence reads load each link type in one query and group the rows by item with this helper, so
 * the order of each list in the response comes from it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-07
 */
@DisplayName("Grouping link rows by the item they belong to")
class ComplianceLinkGrouperUnitTest {

    // The grouper has no dependencies, so the test builds it directly.
    private final ComplianceLinkGrouper grouper = new ComplianceLinkGrouper();

    /**
     * Purpose:
     * Pins how a link row is added to the group of its item.
     *
     * Bigger picture:
     * Link rows arrive sorted by the query, so each group must keep every row in the order it arrived.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Adding a link row to the group of its item")
    class AddTo {

        /**
         * Purpose:
         * Checks that values added for two keys stay apart and keep the order they were added in within each key.
         *
         * Bigger picture:
         * Link rows arrive sorted by the query, so the grouped lists must keep that order for the response.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("Rows of two items stay apart, and each item's rows keep the order they arrived in")
        void valuesOfTwoKeys_areGroupedInTheirOrder() {
            // Arrange: two items and no groups yet.
            UUID firstItem = UUID.randomUUID();
            UUID secondItem = UUID.randomUUID();
            Map<UUID, List<String>> groups = new HashMap<>();

            // Act: the rows of both items arrive interleaved.
            grouper.addTo(groups, firstItem, "a");
            grouper.addTo(groups, secondItem, "b");
            grouper.addTo(groups, firstItem, "c");

            // Assert: each item holds only its own rows, in arrival order.
            assertThat(grouper.linksOf(groups, firstItem)).containsExactly("a", "c");
            assertThat(grouper.linksOf(groups, secondItem)).containsExactly("b");
        }

        /**
         * Purpose:
         * Checks that the same value added twice for one key is kept twice, in place.
         *
         * Bigger picture:
         * The grouper keeps every row the query returns, as a grouping into lists does; removing duplicates is left
         * to the query, so a change here would hide rows silently.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("A row that arrives twice for one item is kept twice, in place")
        void sameValueTwice_keepsBothInTheirOrder() {
            // Arrange: one item and no groups yet.
            UUID item = UUID.randomUUID();
            Map<UUID, List<String>> groups = new HashMap<>();

            // Act: the same row arrives twice with another row between.
            grouper.addTo(groups, item, "a");
            grouper.addTo(groups, item, "b");
            grouper.addTo(groups, item, "a");

            // Assert: the item holds all three rows in arrival order.
            assertThat(grouper.linksOf(groups, item)).containsExactly("a", "b", "a");
        }
    }

    /**
     * Purpose:
     * Pins how the grouped rows of one item are read.
     *
     * Bigger picture:
     * Every item in a read answers a list, also an item that has no link rows.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     */
    @Nested
    @DisplayName("Reading the link rows of one item")
    class LinksOf {

        /**
         * Purpose:
         * Checks that a key without values gives an empty list and that writing to it leaves the groups unchanged.
         *
         * Bigger picture:
         * An item without links answers an empty list, and a caller changing it must not plant a key in the shared
         * groups.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-06
         * @updated 2026-12-07
         */
        @Test
        @DisplayName("An item without rows gets a fresh empty list, and adding to it leaves the groups unchanged")
        void keyWithoutValues_returnsAnEmptyListThatIsNotStored() {
            // Arrange: no item has rows yet.
            Map<UUID, List<String>> groups = new HashMap<>();

            // Act
            // The read asks for an item without rows.
            List<String> links = grouper.linksOf(groups, UUID.randomUUID());
            // The caller adds a row to the list it got.
            links.add("x");

            // Assert: the shared groups still hold no item.
            assertThat(groups).isEmpty();
        }
    }
}
