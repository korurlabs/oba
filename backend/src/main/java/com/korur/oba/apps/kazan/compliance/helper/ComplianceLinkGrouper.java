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
 * Groups the rows of a link query by the ID of the item they belong to, so the query
 * services read each link type once for a whole list and then hand every item its own
 * links, in the order the query returned them.
 */
@Component
public class ComplianceLinkGrouper {

    /**
     * Adds the value to the group of its key, starting the group on the first value.
     *
     * @param groups the groups so far, changed in place
     * @param key    the ID of the item the value belongs to
     * @param value  the value to add
     * @param <T>    the type of the values
     */
    public <T> void addTo(Map<UUID, List<T>> groups, UUID key, T value) {
        List<T> group = groups.get(key);
        if (group == null) {
            group = new ArrayList<>();
            groups.put(key, group);
        }
        group.add(value);
    }

    /**
     * Returns the group of the key.
     *
     * @param groups the groups
     * @param key    the ID of the item
     * @param <T>    the type of the values
     * @return the values of the key in the order they were added, or a new empty list
     *         when the key has none
     */
    public <T> List<T> linksOf(Map<UUID, List<T>> groups, UUID key) {
        List<T> group = groups.get(key);
        if (group == null) {
            return new ArrayList<>();
        }
        return group;
    }
}
