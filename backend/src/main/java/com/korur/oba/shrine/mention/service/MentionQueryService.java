package com.korur.oba.shrine.mention.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.mention.dto.request.MentionedInQueryRequest;
import com.korur.oba.shrine.mention.dto.response.MentionSourceResponse;

/**
 * Purpose:
 * Read side of entity mentions: which objects mention a given object, limited to what the caller may read.
 *
 * Bigger picture:
 * Readability is asked of each type's mention provider, never of another domain's tables.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public interface MentionQueryService {

    /**
     * Purpose:
     * Lists readable sources mentioning one object, newest first by createdAt then id, filtered by app access
     * then provider; an omitted (unreadable or soft-deleted) source is listed again once restored. Every
     * query is filtered on the caller's organization; MentionConstant.MENTIONED_IN_MAX_ROWS bounds the rows
     * read before filtering.
     *
     * Bigger picture:
     * Membership is not checked here: organizationId must be the organization header verified by
     * RequiredUserAccessInterceptor, the caller's membership already checked, because providers trust it.
     *
     * @docType STANDARD
     * @author Kadir Kara
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param organizationId the interceptor-verified organization, the caller's membership already checked
     * @param user           the acting user, whose read rules apply
     * @param request        the type and id of the mentioned object
     * @return the readable sources, newest first; empty when nothing readable mentions the object
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException MEN_NOT_001 when the target
     *         is unknown, deleted, of another organization, in an app closed to the caller or refused
     */
    List<MentionSourceResponse> listMentionedIn(UUID organizationId, User user, MentionedInQueryRequest request);
}
