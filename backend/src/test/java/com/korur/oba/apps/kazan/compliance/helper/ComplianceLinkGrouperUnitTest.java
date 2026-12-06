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
 * Grouping link rows by item: values keep their order within a key, keys stay apart,
 * and a key without values gives a fresh empty list.
 */
class ComplianceLinkGrouperUnitTest {

    private final ComplianceLinkGrouper grouper = new ComplianceLinkGrouper();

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

    @Test
    void linksOf_keyWithoutValues_returnsAnEmptyListThatIsNotStored() {
        Map<UUID, List<String>> groups = new HashMap<>();

        List<String> links = grouper.linksOf(groups, UUID.randomUUID());
        links.add("x");

        assertThat(groups).isEmpty();
    }
}
