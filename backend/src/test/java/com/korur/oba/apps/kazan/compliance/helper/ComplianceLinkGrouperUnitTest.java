package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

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
 * @updated 2026-12-06
 */
class ComplianceLinkGrouperUnitTest {

    // The grouper has no dependencies, so the test builds it directly.
    private final ComplianceLinkGrouper grouper = new ComplianceLinkGrouper();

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
     * @updated 2026-12-06
     */
    @Test
    void addTo_valuesOfTwoKeys_areGroupedInTheirOrder() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        Map<UUID, List<String>> groups = new HashMap<>();

        grouper.addTo(groups, first, "a");
        grouper.addTo(groups, second, "b");
        grouper.addTo(groups, first, "c");

        assertThat(grouper.linksOf(groups, first)).containsExactly("a", "c");
        assertThat(grouper.linksOf(groups, second)).containsExactly("b");
    }

    /**
     * Purpose:
     * Checks that the same value added twice for one key is kept twice, in place.
     *
     * Bigger picture:
     * The grouper keeps every row the query returns, as a grouping into lists does; removing duplicates is left to the
     * query, so a change here would hide rows silently.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void addTo_sameValueTwice_keepsBothInTheirOrder() {
        UUID key = UUID.randomUUID();
        Map<UUID, List<String>> groups = new HashMap<>();

        grouper.addTo(groups, key, "a");
        grouper.addTo(groups, key, "b");
        grouper.addTo(groups, key, "a");

        assertThat(grouper.linksOf(groups, key)).containsExactly("a", "b", "a");
    }

    /**
     * Purpose:
     * Checks that a key without values gives an empty list and that writing to it leaves the groups unchanged.
     *
     * Bigger picture:
     * An item without links answers an empty list, and a caller changing it must not plant a key in the shared groups.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     */
    @Test
    void linksOf_keyWithoutValues_returnsAnEmptyListThatIsNotStored() {
        Map<UUID, List<String>> groups = new HashMap<>();

        List<String> links = grouper.linksOf(groups, UUID.randomUUID());
        links.add("x");

        assertThat(groups).isEmpty();
    }
}
