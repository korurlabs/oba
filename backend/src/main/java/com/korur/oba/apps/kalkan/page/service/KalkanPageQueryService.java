package com.korur.oba.apps.kalkan.page.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kalkan.page.dto.response.KalkanPageDetailResponse;
import com.korur.oba.apps.kalkan.page.dto.response.KalkanPageListResponse;
import com.korur.oba.apps.kalkan.page.dto.response.KalkanPageRecentResponse;
import com.korur.oba.apps.kalkan.page.dto.response.KalkanPageRevisionDetailResponse;
import com.korur.oba.apps.kalkan.page.dto.response.KalkanPageRevisionListResponse;
import com.korur.oba.apps.kalkan.page.dto.response.KalkanPageTrashResponse;
import com.korur.oba.apps.kalkan.page.entity.KalkanPage;
import com.korur.oba.apps.kalkan.page.enums.KalkanLocale;
import com.korur.oba.apps.kalkan.permission.enums.KalkanLevel;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Reads the {@link KalkanPage}s of an organization.
 *
 * {@link #getEntity} performs no access check: callers check the caller's level on the page's root
 * through {@link com.korur.oba.apps.kalkan.permission.service.KalkanAccessQueryService} after
 * loading it. The response reads check the level themselves.
 */
public interface KalkanPageQueryService {

    /**
     * Loads a live page of the organization.
     *
     * A page of another organization answers the same 404 as an unknown id, so its existence is
     * not revealed.
     *
     * @param organizationId the organization of the request
     * @param pageId         the page
     * @return the page
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KLK_NOT_001 when the
     *         organization has no such live page
     */
    KalkanPage getEntity(UUID organizationId, UUID pageId);

    /**
     * Loads a live page by id, from any organization.
     *
     * Performs no organization filter, unlike {@link #getEntity}: the caller reads the organization
     * from the page and compares it with the request's before it checks the caller's level.
     *
     * @param pageId the page
     * @return the page
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KLK_NOT_001 when no
     *         live page has the id
     */
    KalkanPage getEntityById(UUID pageId);

    /**
     * Loads the live pages of the organization among the given ids, in one query.
     *
     * Performs no access check, like {@link #getEntity}: the caller checks the caller's level on
     * each page's root. Callers pass a bounded number of ids, such as the ids of one mention list,
     * because the ids become one IN list of bind parameters.
     *
     * @param organizationId the organization of the request
     * @param pageIds        the pages; null or empty reads nothing
     * @return the live pages of that organization; ids of another organization, deleted and unknown
     *         ids are left out
     */
    List<KalkanPage> getEntities(UUID organizationId, Collection<UUID> pageIds);

    /**
     * Searches the live pages of the organization whose live title in any locale contains the text,
     * case ignored, each page once, last change first.
     *
     * Performs no access check, like {@link #getEntity}: the caller checks the caller's level on
     * each page's root. A percent, underscore or backslash in the text matches itself.
     *
     * @param organizationId the organization of the request
     * @param search         the text; null, blank or longer than
     *                       {@link com.korur.oba.apps.kalkan.page.constant.KalkanPageConstant#TITLE_SEARCH_MAX_LENGTH}
     *                       after stripping matches nothing
     * @param amount         the most pages to return; below one matches nothing, above
     *                       {@link com.korur.oba.apps.kalkan.page.constant.KalkanPageConstant#TITLE_SEARCH_MAX_AMOUNT}
     *                       is cut to it
     * @return the matching pages
     */
    List<KalkanPage> searchByTitle(UUID organizationId, String search, int amount);

    /**
     * Reads the first live title in {@link KalkanLocale} order of each given page, in one query.
     *
     * Performs no access check and no organization filter: the caller loads the pages through a read
     * scoped to the organization and checks the caller's level on each page's root first. It takes
     * loaded pages instead of ids, so a title cannot be read by a bare id.
     *
     * @param pages the pages; null or empty reads nothing
     * @return the title by page id; a page without a live title is left out
     */
    Map<UUID, String> getFirstTitles(Collection<KalkanPage> pages);

    /**
     * Lists every live page under the roots the caller can see, flat, parents before children.
     *
     * @param user           the caller
     * @param organizationId the organization of the request
     * @return the pages; a root carries the caller's level
     */
    List<KalkanPageListResponse> getTree(User user, UUID organizationId);

    /**
     * Reads a page with its translations; needs VIEW on its root.
     *
     * @param user           the caller
     * @param organizationId the organization of the request
     * @param pageId         the page
     * @return the page
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KLK_NOT_001 when the
     *         page is missing or hidden from the caller
     */
    KalkanPageDetailResponse getPage(User user, UUID organizationId, UUID pageId);

    /**
     * Builds the response of a live page the caller was already checked for.
     *
     * @param page  the page
     * @param level the caller's level on its root
     * @return the page with its live translations
     */
    KalkanPageDetailResponse toDetailResponse(KalkanPage page, KalkanLevel level);

    /**
     * Lists the history of a live page, every translation's revisions without their bodies; needs
     * VIEW on its root.
     *
     * @param user           the caller
     * @param organizationId the organization of the request
     * @param pageId         the page
     * @return the revisions, newest page version first
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KLK_NOT_001 when the
     *         page is missing or hidden from the caller
     */
    List<KalkanPageRevisionListResponse> getRevisions(User user, UUID organizationId, UUID pageId);

    /**
     * Reads one revision of a live page with its body; needs VIEW on its root.
     *
     * @param user           the caller
     * @param organizationId the organization of the request
     * @param pageId         the page
     * @param revisionId     the revision
     * @return the revision
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException KLK_NOT_001 when the
     *         page is missing or hidden from the caller; KLK_NOT_002 when the page has no such
     *         revision
     */
    KalkanPageRevisionDetailResponse getRevision(User user, UUID organizationId, UUID pageId, UUID revisionId);

    /**
     * Lists the deletes the caller may undo, newest first: the top page of every delete, a deleted
     * root when the caller holds MANAGE on it and any other page when the caller holds EDIT or more
     * on its root, the same levels a restore checks.
     *
     * @param user           the caller
     * @param organizationId the organization of the request
     * @param locale         the locale of the titles; null for each page's first title
     * @return one entry per delete
     */
    List<KalkanPageTrashResponse> getTrash(User user, UUID organizationId, KalkanLocale locale);

    /**
     * Lists the most recently changed live pages under the roots the caller can see.
     *
     * @param user           the caller
     * @param organizationId the organization of the request
     * @param limit          the most pages to return
     * @param locale         the locale of the titles; null for each page's first title
     * @return the pages, last change first
     */
    List<KalkanPageRecentResponse> getRecent(User user, UUID organizationId, int limit, KalkanLocale locale);
}
