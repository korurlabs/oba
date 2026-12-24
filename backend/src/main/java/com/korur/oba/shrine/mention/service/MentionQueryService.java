package com.korur.oba.shrine.mention.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.internal.MentionRow;
import com.korur.oba.shrine.mention.dto.request.MentionedInQueryRequest;
import com.korur.oba.shrine.mention.dto.request.MentionResolveRequest;
import com.korur.oba.shrine.mention.dto.request.MentionTargetQueryRequest;
import com.korur.oba.shrine.mention.dto.response.MentionSourceResponse;
import com.korur.oba.shrine.mention.dto.response.MentionTargetResponse;
import com.korur.oba.shrine.mention.enums.MentionEntityType;

/**
 * Purpose:
 * Read side of entity mentions: which objects mention a given object, resolving mentioned items to their current
 * label and link, and searching for items to mention, all limited to what the caller may read. Only
 * {@link #listBySources} checks no access: it gives an app the stored mentions of its own sources.
 *
 * Bigger picture:
 * Readability is asked of each type's mention provider, never of another domain's tables.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-22
 */
public interface MentionQueryService {

    /**
     * Purpose:
     * Lists sources mentioning one object, newest first (createdAt, then id), that app access and then the provider
     * let the caller read; MentionConstant.MENTIONED_IN_MAX_ROWS bounds the organization's rows read before filtering.
     *
     * Bigger picture:
     * Membership is not checked here; providers trust organizationId as verified by RequiredUserAccessInterceptor.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the interceptor-verified organization, the caller's membership already checked
     * @param user           the acting user, whose read rules apply
     * @param request        the type and id of the mentioned object
     * @return the readable sources, newest first, or empty; an unreadable or soft-deleted source returns once restored
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException MEN_NOT_001 if the target is unreadable
     */
    List<MentionSourceResponse> listMentionedIn(UUID organizationId, User user, MentionedInQueryRequest request);

    /**
     * Purpose:
     * Resolves mentioned items to their current label, app and in-app path, so a stored mention reads as a name
     * instead of an id. An item the caller may not read is left out exactly like one that does not exist.
     *
     * Bigger picture:
     * Checks neither membership nor the request's shape:
     * {@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor} must have verified the caller's
     * membership of organizationId, and the request must have passed Bean Validation, which bounds the lookups.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the interceptor-verified organization, the caller's membership already checked
     * @param user           the acting user, whose read rules apply
     * @param request        the validated types and ids of the mentioned items
     * @return the readable items in request order, a repeated item once at its first place; empty if none is readable
     */
    List<MentionTargetResponse> resolveMentions(UUID organizationId, User user, MentionResolveRequest request);

    /**
     * Purpose:
     * Searches the items the caller can mention by text, grouped by type in the order of
     * {@link com.korur.oba.shrine.mention.enums.MentionEntityType}. Within a type the order is the one its
     * {@link com.korur.oba.shrine.mention.provider.MentionProvider} gives. A type whose app is closed to the caller
     * is left out without a hint.
     *
     * Bigger picture:
     * Checks neither membership nor the request's bounds:
     * {@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor} must have verified the caller's
     * membership of organizationId, and the request must have passed Bean Validation, which refuses a blank text
     * that would match everything.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the interceptor-verified organization, the caller's membership already checked
     * @param user           the acting user, whose read rules apply
     * @param request        the validated text, the types to search (null or empty for every type) and the most
     *                       results per type
     * @return the readable matches, at most the requested amount per type; empty if nothing matches
     */
    List<MentionTargetResponse> listMentionTargets(UUID organizationId, User user, MentionTargetQueryRequest request);

    /**
     * Purpose:
     * Reads the stored mentions of several sources of one type in one query, for the app that owns the sources.
     *
     * Bigger picture:
     * Checks no access. The caller must have verified the organization and that the reader may read every one of
     * these sources, and must bound the number of ids, because no limit applies here. {@link MentionRow} states
     * who may show a label.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the verified organization; a source of another organization gives no rows
     * @param sourceType     the kind of entity whose text holds the mentions
     * @param sourceIds      the sources to read, already found readable and bounded; none gives an empty map
     * @return the mentions per source in position order; a source without mentions has no entry
     */
    Map<UUID, List<MentionRow>> listBySources(UUID organizationId, MentionEntityType sourceType,
                                              Collection<UUID> sourceIds);
}
