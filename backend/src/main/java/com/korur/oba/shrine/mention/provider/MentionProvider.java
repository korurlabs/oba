package com.korur.oba.shrine.mention.provider;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * Read rules of one kind of mentionable entity (members, tickets, policies, pages): it searches the
 * entities for the mention picker, resolves mentioned ids to targets, and tells which users may read
 * a mention of one entity.
 *
 * Bigger picture:
 * The mention domain knows nothing about the apps that own the mentioned entities, so it cannot
 * decide on its own who may see one. The app that owns an entity implements this interface as a
 * Spring bean, and the mention domain depends only on this interface, never on the implementation.
 * Each {@link MentionEntityType} constant has exactly one provider: the value of {@link #type()} is
 * unique among all providers, and a constant with no provider or with two stops the application at
 * startup, so no mention type can ship without its read rules.
 *
 * Organization scope:
 * Every read is scoped to the given organization. A provider loads entities and users only through a
 * query that filters on that organization, never by id alone. An id of another organization counts
 * as absent, exactly like an unknown id: {@link #search} never returns it, {@link #resolveReadable}
 * leaves it out, and {@link #filterReaders} returns an empty set when the entity is outside the
 * organization.
 *
 * Who checks what:
 * For {@link #search} and {@link #resolveReadable} only, the caller has already checked that the
 * acting user is an active member of the organization and may open the app of the entity type; the
 * provider then applies the read rules of its entity, such as board membership, role or level.
 * {@link #filterReaders} relies on no check by its caller: it returns only the given users who are
 * active members of the organization and pass the read rules of the entity, because its callers pass
 * candidate users who were never checked, such as the recipients of an inbox notification.
 *
 * Absent and unreadable entities:
 * A deleted entity, an unknown id and an entity the user may not read are all left out of the
 * result, and none of them throws, so a caller cannot tell them apart and learns nothing about an
 * entity it may not read. A soft-deleted entity counts as deleted.
 *
 * Search text:
 * The search text is untrusted input typed by the user and is matched as plain text only: in memory
 * on already scoped rows, or in a query only through the owning app's parameterized search predicate
 * with the LIKE wildcards in it escaped. It is never concatenated into a query and never written to
 * a log, because it may hold a name.
 *
 * Arguments:
 * Every collection argument is non-null; an empty one reads nothing and returns an empty result.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public interface MentionProvider {

    /**
     * The kind of entity this provider serves. No two providers return the same type; a second one
     * stops the application at startup.
     *
     * @return the mention entity type of this provider
     */
    MentionEntityType type();

    /**
     * Searches the entities of the organization that the acting user may read and whose label
     * matches the search text, for the mention picker. The caller has already checked the acting
     * user's membership of the organization and access to the app.
     *
     * @param user   the acting user, whose read rules on the entities apply
     * @param orgId  the organization whose entities are searched; nothing outside it is returned
     * @param search the untrusted text typed in the picker, or null; matched as plain text, never
     *               concatenated into a query and never logged
     * @param amount the most targets to return; below 1 nothing is read
     * @return the matching readable targets in a stable order, so the same call returns them in the
     *         same order, at most amount of them
     */
    List<MentionTargetSummary> search(User user, UUID orgId, String search, int amount);

    /**
     * Resolves the requested ids that the acting user may read in the organization. The caller has
     * already checked the acting user's membership of the organization and access to the app. An id
     * of another organization, of a deleted entity, of an unknown entity or of an entity the user may
     * not read is left out, never thrown for.
     *
     * @param user  the acting user, whose read rules on the entities apply
     * @param orgId the organization the entities must belong to
     * @param ids   the entity ids to resolve, non-null
     * @return the target of each readable id, by id; never an entry for an id that was not requested
     */
    Map<UUID, MentionTargetSummary> resolveReadable(User user, UUID orgId, Collection<UUID> ids);

    /**
     * Tells which of the given users may read a mention of one entity. It relies on no check by the
     * caller: a returned user is an active member of the organization and passes the read rules of
     * the entity.
     *
     * @param orgId    the organization of the mention
     * @param entityId the mentioned entity
     * @param userIds  the users who might read the mention, unchecked, non-null
     * @return the subset of the given users who may read the mention; empty when the entity is
     *         deleted, unknown or outside the organization
     */
    Set<UUID> filterReaders(UUID orgId, UUID entityId, Collection<UUID> userIds);
}
