package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party

// 3. Java SDK
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceLinkReplacementInternal;

/**
 * Purpose:
 * Makes a managed link set of a compliance item hold exactly the wanted entities: it removes the links that are no
 * longer wanted and adds the wanted ones that are missing, matching both by ID.
 *
 * Bigger picture:
 * Shared by the control, risk and evidence mapper helpers for every link set an edit replaces (requirements, assets,
 * vulnerabilities, controls), so the rule lives in one place. A kept link is left as it is, so Hibernate neither deletes
 * nor rewrites its join row; a removed link loses its join row on flush. The counts feed the log line of the write.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-07
 * @updated 2026-12-07
 */
@Component
public class ComplianceLinkSetReplacer {

    /**
     * Purpose:
     * Replaces the entities of a managed link set with the wanted ones and counts the links added and removed.
     *
     * Bigger picture:
     * The unwanted links go first, then the missing ones are added in the order of the wanted list, so the set ends up
     * with exactly the wanted entities. Entities are matched by the ID that idOf reads, because the wanted entities and
     * the linked ones may be different instances of the same row.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param currentLinks the managed link set of the item, changed in place
     * @param wanted the wanted entities, without duplicates, in the order the validator returned them
     * @param idOf reads the ID of an entity, such as ComplianceAsset::getId
     * @param <T> the type of the linked entities
     * @return the wanted entities and how many links were added and removed
     */
    public <T> ComplianceLinkReplacementInternal<T> replace(Set<T> currentLinks, List<T> wanted,
                                                           Function<T, UUID> idOf) {
        int removed = removeUnwantedLinks(currentLinks, wanted, idOf);
        int added = addMissingLinks(currentLinks, wanted, idOf);
        return new ComplianceLinkReplacementInternal<>(wanted, added, removed);
    }

    /**
     * Purpose:
     * Removes the links to entities that are not wanted any more.
     *
     * Bigger picture:
     * First half of {@link #replace}. The wanted links stay as they are, so their join rows are not rewritten.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param currentLinks the managed link set, changed in place
     * @param wanted the wanted entities
     * @param idOf reads the ID of an entity
     * @param <T> the type of the linked entities
     * @return how many links were removed
     */
    private static <T> int removeUnwantedLinks(Set<T> currentLinks, List<T> wanted, Function<T, UUID> idOf) {
        Set<UUID> wantedIds = new HashSet<>();
        // Note the ID of every wanted entity, so each linked one is checked with a quick lookup.
        for (T entity : wanted) {
            wantedIds.add(idOf.apply(entity));
        }
        int removed = 0;
        // Walk every current link with an iterator, so an unwanted one can be removed while walking.
        Iterator<T> current = currentLinks.iterator();
        while (current.hasNext()) {
            T linked = current.next();
            // A link the admin no longer picked must go; Hibernate deletes its join row on flush.
            if (!wantedIds.contains(idOf.apply(linked))) {
                current.remove();
                removed++;
            }
        }
        return removed;
    }

    /**
     * Purpose:
     * Adds the wanted entities the set does not link yet.
     *
     * Bigger picture:
     * Second half of {@link #replace}, run after {@link #removeUnwantedLinks}, so the set then holds exactly the wanted
     * entities. An entity already linked is matched by ID and not added again.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-07
     * @updated 2026-12-07
     * @param currentLinks the managed link set, changed in place
     * @param wanted the wanted entities
     * @param idOf reads the ID of an entity
     * @param <T> the type of the linked entities
     * @return how many links were added
     */
    private static <T> int addMissingLinks(Set<T> currentLinks, List<T> wanted, Function<T, UUID> idOf) {
        Set<UUID> linkedIds = new HashSet<>();
        // Note the ID of every entity linked now, so no entity is linked twice.
        for (T entity : currentLinks) {
            linkedIds.add(idOf.apply(entity));
        }
        int added = 0;
        // Walk the wanted entities in their order, so new links are added in that order.
        for (T entity : wanted) {
            // Only an entity without a link yet is added; a kept link stays as it is.
            if (!linkedIds.contains(idOf.apply(entity))) {
                currentLinks.add(entity);
                linkedIds.add(idOf.apply(entity));
                added++;
            }
        }
        return added;
    }
}
