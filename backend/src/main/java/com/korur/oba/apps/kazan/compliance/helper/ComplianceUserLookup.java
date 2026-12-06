package com.korur.oba.apps.kazan.compliance.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Loads the users behind the user IDs of a whole list of compliance items in one call and hands them back by ID.
 *
 * Bigger picture:
 * Assets, risks and evidence keep the members who created, last saved or collected them as plain user IDs, never as
 * relations, so the compliance domain never walks into the identity domain. The asset, risk and evidence query services
 * collect the IDs of every row they answer with and call this helper once, so the number of user queries of a list does
 * not grow with the number of rows. The users are read through
 * {@link UserQueryService#getUserEntitiesByIds}, the identity domain's own query service.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 */
@Component
@RequiredArgsConstructor
public class ComplianceUserLookup {

    // Reads the users of the identity domain by ID.
    private final UserQueryService userQueryService;

    /**
     * Purpose:
     * Returns the users behind the given IDs, keyed by ID. Null IDs and duplicates are skipped.
     *
     * Bigger picture:
     * A stored user ID is null once its user is deleted, and the same member often saved many rows of one list, so the
     * IDs are cleaned first and the identity domain is asked once, or not at all when no ID is left. An ID whose user
     * is not found is simply absent from the map, so the caller shows the stored ID without a name.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-06
     * @updated 2026-12-06
     * @param userIds the user IDs of the rows, possibly null or repeated
     * @return the found users by ID; empty when no ID was given
     */
    public Map<UUID, User> usersByIds(Collection<UUID> userIds) {
        // 1. Collect each real ID once
        Set<UUID> wanted = new LinkedHashSet<>();
        // Goal: one user query per list. We walk the IDs of every row and keep each member once.
        for (UUID userId : userIds) {
            // A deleted member leaves a null ID behind; there is no user to load for it, so we skip it.
            if (userId != null) {
                wanted.add(userId);
            }
        }

        // 2. Load the users in one call
        Map<UUID, User> users = new HashMap<>();
        // No ID left means no row names a member, so no query is needed.
        if (wanted.isEmpty()) {
            return users;
        }
        // Goal: the mapper finds each row's member by ID. We key every loaded user by its ID.
        for (User user : userQueryService.getUserEntitiesByIds(new ArrayList<>(wanted))) {
            users.put(user.getId(), user);
        }
        return users;
    }
}
