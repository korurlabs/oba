package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Groups the rows of a link query by the ID of the item they belong to, so the query services read each link type once
 * for a whole list and then hand every item its own links, in the order the query returned them.
 *
 * Bigger picture:
 * Shared by the asset, risk and evidence query services, so the number of queries of a list does not grow with the
 * number of items. A plain loop over a map keeps the grouping explicit and the order of the query intact.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Component
public class ComplianceLinkGrouper {

    /**
     * Purpose:
     * Adds the value to the group of its key, starting the group on the first value.
     *
     * Bigger picture:
     * Called once per link row while a query service walks the rows of one link query.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param groups the groups so far, changed in place
     * @param key the ID of the item the value belongs to
     * @param value the value to add
     * @param <T> the type of the values
     */
    public <T> void addTo(Map<UUID, List<T>> groups, UUID key, T value) {
        List<T> group = groups.get(key);
        // The first value of a key has no group yet, so we start one and file it in the map.
        if (group == null) {
            group = new ArrayList<>();
            groups.put(key, group);
        }
        // Append, so the group keeps the order in which the query returned its rows.
        group.add(value);
    }

    /**
     * Purpose:
     * Returns the group of the key.
     *
     * Bigger picture:
     * Called once per listed item when its response is built. A new empty list for an item without links lets the
     * mapper always receive a list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param groups the groups
     * @param key the ID of the item
     * @param <T> the type of the values
     * @return the values of the key in the order they were added, or a new empty list when the key has none
     */
    public <T> List<T> linksOf(Map<UUID, List<T>> groups, UUID key) {
        List<T> group = groups.get(key);
        // An item without links answers a new empty list, so the mapper never receives null.
        if (group == null) {
            return new ArrayList<>();
        }
        return group;
    }
}
