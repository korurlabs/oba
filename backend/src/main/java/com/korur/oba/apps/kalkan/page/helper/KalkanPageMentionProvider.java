package com.korur.oba.apps.kalkan.page.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kalkan.page.constant.KalkanPageConstant;
import com.korur.oba.apps.kalkan.page.constant.helper.KalkanPageMentionProviderLogConstant;
import com.korur.oba.apps.kalkan.page.entity.KalkanPage;
import com.korur.oba.apps.kalkan.page.service.KalkanPageQueryService;
import com.korur.oba.apps.kalkan.permission.enums.KalkanLevel;
import com.korur.oba.apps.kalkan.permission.service.KalkanAccessQueryService;
import com.korur.oba.apps.kalkan.permission.service.KalkanPermissionQueryService;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.provider.MentionProvider;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Finds the Kalkan pages of one organization as mention targets, labelled with the page's first title
 * and linked to the page in Kalkan.
 *
 * Bigger picture:
 * A page is readable only with a level on its root: an owner has one on every page, and an admin,
 * member or guest needs a grant. This provider also checks the account status and Kalkan access of
 * the acting user itself, on top of the check of its caller, so anyone else costs no page query. A
 * deleted, unknown, unreadable or other organization's page is left out, never thrown for.
 *
 * Organization scope of the levels:
 * {@link KalkanAccessQueryService#resolveLevels} trusts its caller that every root belongs to the
 * organization, and answers MANAGE to an owner for any root. It therefore gets only the roots of
 * pages that a read scoped to the organization returned, never a requested id.
 *
 * Readers of a page mention:
 * {@link KalkanPermissionQueryService#findActiveGrantees} applies the full read rule to people with a
 * grant and leaves out owners without one. Those come from
 * {@link OrganizationMemberQueryService#findActiveUserIdsByRoles}, which checks the account and the
 * membership, and {@link AppAccessQueryService#findUserIdsWithAppAccess}, which checks the
 * organization and Kalkan access; an owner has to be in both results.
 *
 * No log line carries the search text or a page title, only ids, counts and yes or no answers.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@Component
@RequiredArgsConstructor
public class KalkanPageMentionProvider implements MentionProvider {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KalkanPageMentionProvider.class);

    private final KalkanPageQueryService kalkanPageQueryService;

    private final KalkanAccessQueryService kalkanAccessQueryService;

    private final KalkanPermissionQueryService kalkanPermissionQueryService;

    private final AppAccessQueryService appAccessQueryService;

    private final OrganizationMemberQueryService organizationMemberQueryService;

    private final LoggingService loggingService;

    /** {@inheritDoc} */
    @Override
    public MentionEntityType type() {
        return MentionEntityType.KALKAN_PAGE;
    }

    /**
     * {@inheritDoc} Empty, without a page query, for an amount below one or a user who may not open
     * Kalkan; at most {@link KalkanPageConstant#MENTION_SEARCH_MAX_AMOUNT} targets are returned, last
     * change first. The search text is never logged.
     *
     * A page matches on its title in any language, while its label is always its first title, Turkish
     * before English. A page found by its English title can therefore have a label that does not hold
     * the search text.
     *
     * The level of the user is checked on the last changed matches only, at most
     * {@link KalkanPageConstant#TITLE_SEARCH_MAX_AMOUNT} of them, so a user with few grants can miss an
     * older match that is readable.
     */
    @Override
    public List<MentionTargetSummary> search(User user, UUID orgId, String search, int amount) {
        // Record what was asked; the search text is left out because it may hold a name.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.TARGETS_SEARCHING, amount);
        // Find out whether the user may open Kalkan; a picker that wants no target is no reader.
        boolean kalkanReader = isKalkanReader(orgId, user, amount);
        // Read the last changed matching pages, unless the user may not open Kalkan.
        List<KalkanPage> matchingPages = findMatchingPages(orgId, search, amount, kalkanReader);
        // Look up what the user may do on the root of each match, because the root decides access.
        Map<UUID, KalkanLevel> levelsOnRoots = findLevelsOnRoots(orgId, user, matchingPages);
        // The picker shows a short list, whatever amount was asked for.
        int mostTargets = Math.min(amount, KalkanPageConstant.MENTION_SEARCH_MAX_AMOUNT);
        // Keep the first readable matches; unreadable ones take no place in the list.
        List<KalkanPage> readablePages = selectReadablePages(matchingPages, levelsOnRoots, mostTargets);
        // Read the titles of the readable pages only.
        Map<UUID, String> firstTitles = kalkanPageQueryService.getFirstTitles(readablePages);
        // Describe every readable page as a mention target with its title and address.
        List<MentionTargetSummary> pageTargets = buildPageTargets(readablePages, firstTitles);
        // Record how many targets the picker gets.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.TARGETS_SEARCHED, pageTargets.size());
        return pageTargets;
    }

    /**
     * {@inheritDoc} Empty, without a page query, for no ids or a user who may not open Kalkan. The
     * caller bounds the number of ids, which are read in one query and never cut here.
     */
    @Override
    public Map<UUID, MentionTargetSummary> resolveReadable(User user, UUID orgId, Collection<UUID> ids) {
        // Record how many pages were asked for.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.TARGETS_RESOLVING, ids.size());
        // Find out whether the user may open Kalkan; a request for no page is no reader.
        boolean kalkanReader = isKalkanReader(orgId, user, ids.size());
        // Read the asked pages that live in the organization, unless the user may not open Kalkan.
        List<KalkanPage> requestedPages = findRequestedPages(orgId, ids, kalkanReader);
        // Look up what the user may do on the root of each page, because the root decides access.
        Map<UUID, KalkanLevel> levelsOnRoots = findLevelsOnRoots(orgId, user, requestedPages);
        // Keep every page the user may read.
        List<KalkanPage> readablePages = selectReadablePages(requestedPages, levelsOnRoots, requestedPages.size());
        // Read the titles of the readable pages only.
        Map<UUID, String> firstTitles = kalkanPageQueryService.getFirstTitles(readablePages);
        // Describe every readable page as a mention target with its title and address.
        List<MentionTargetSummary> pageTargets = buildPageTargets(readablePages, firstTitles);
        // Hand the targets out by page, so the caller finds the one of each mention.
        Map<UUID, MentionTargetSummary> targetOfEachPage = buildTargetOfEachPage(pageTargets);
        // Record how many of the asked pages resolved.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.TARGETS_RESOLVED, ids.size(), targetOfEachPage.size());
        return targetOfEachPage;
    }

    /**
     * {@inheritDoc} Readers are people with a grant on the page's root, and owners, who need none; all
     * of them with an active account and membership and Kalkan access in an active organization. They
     * come back in the given order. Empty, without a member or access query, when the page is not in
     * the organization, the page id is null or no user is given.
     */
    @Override
    public Set<UUID> filterReaders(UUID orgId, UUID entityId, Collection<UUID> userIds) {
        // Record which page's mention is checked and for how many users.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.READERS_FILTERING, entityId, userIds.size());
        // Find the mentioned page if it still lives in the organization, unless no user is to be checked.
        List<KalkanPage> mentionedPages = findMentionedPage(orgId, entityId, userIds);
        // Find everyone who may read the page: people with a grant, and owners who may open Kalkan.
        Set<UUID> peopleWhoMayRead = findPeopleWhoMayRead(orgId, mentionedPages, userIds);
        // An owner who was not given is no reader here, so start from the given users and keep their order.
        Set<UUID> readers = new LinkedHashSet<>(userIds);
        readers.retainAll(peopleWhoMayRead);
        // Record how many of the given users may read the mention.
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.READERS_FILTERED, entityId, userIds.size(), readers.size());
        return readers;
    }

    /**
     * True when the user has an active account and may open Kalkan in the organization; a call for no
     * user or wanting no target reads nothing and is false.
     */
    private boolean isKalkanReader(UUID orgId, User user, int wantedTargets) {
        UUID userId = null;
        // A call for no user has no id to check.
        if (user != null) {
            userId = user.getId();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.READER_CHECKING, userId, orgId, wantedTargets);
        boolean kalkanReader = false;
        // The access query does not look at the account, so an inactive user is refused before it.
        if (userId != null && wantedTargets > 0 && user.getStatus() == UserStatus.ACTIVE) {
            kalkanReader = appAccessQueryService.hasAppAccess(orgId, userId, App.KALKAN);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.READER_CHECKED, userId, kalkanReader);
        return kalkanReader;
    }

    /** Reads the last changed matching pages, more than wanted because some may be unreadable. */
    private List<KalkanPage> findMatchingPages(UUID orgId, String search, int amount, boolean kalkanReader) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.PAGES_FINDING, amount, kalkanReader);
        List<KalkanPage> matchingPages = List.of();
        // Only a reader costs a query.
        if (kalkanReader) {
            matchingPages = kalkanPageQueryService.searchByTitle(orgId, search,
                    KalkanPageConstant.TITLE_SEARCH_MAX_AMOUNT);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.PAGES_FOUND, matchingPages.size());
        return matchingPages;
    }

    /** Reads the asked pages of the organization; a non-reader reads nothing. */
    private List<KalkanPage> findRequestedPages(UUID orgId, Collection<UUID> ids, boolean kalkanReader) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.PAGES_FINDING, ids.size(), kalkanReader);
        List<KalkanPage> requestedPages = List.of();
        // Only a reader costs a query.
        if (kalkanReader) {
            requestedPages = kalkanPageQueryService.getEntities(orgId, ids);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.PAGES_FOUND, requestedPages.size());
        return requestedPages;
    }

    /**
     * The user's level on the root of each page, asked once per root. The pages must come from a read
     * scoped to the organization (see the class comment). No pages costs no query.
     */
    private Map<UUID, KalkanLevel> findLevelsOnRoots(UUID orgId, User user, List<KalkanPage> pages) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.LEVELS_FINDING, pages.size());
        Set<UUID> roots = new LinkedHashSet<>();
        // Pages of one tree share a root, which is noted once.
        for (KalkanPage page : pages) {
            roots.add(page.getAccessRootId());
        }
        Map<UUID, KalkanLevel> levelsOnRoots = Map.of();
        // Without a page there is no root to ask about, and the user may be missing.
        if (!roots.isEmpty()) {
            levelsOnRoots = kalkanAccessQueryService.resolveLevels(orgId, roots, user);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.LEVELS_FOUND, roots.size(), levelsOnRoots.size());
        return levelsOnRoots;
    }

    /** The first pages, in the given order, on whose root the user holds at least VIEW. */
    private List<KalkanPage> selectReadablePages(List<KalkanPage> pages, Map<UUID, KalkanLevel> levelsOnRoots,
                                                 int mostPages) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.READABLE_PAGES_SELECTING, pages.size(), mostPages);
        List<KalkanPage> readablePages = new ArrayList<>();
        // Look at every page in order, so the result keeps that order.
        for (KalkanPage page : pages) {
            KalkanLevel level = levelsOnRoots.get(page.getAccessRootId());
            // A root without a level hides its pages; only readable pages count towards the most wanted.
            if (level != null && level.isAtLeast(KalkanLevel.VIEW) && readablePages.size() < mostPages) {
                readablePages.add(page);
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.READABLE_PAGES_SELECTED, readablePages.size());
        return readablePages;
    }

    /** The mentioned page when it lives in the organization, else none; a null id or no users reads nothing. */
    private List<KalkanPage> findMentionedPage(UUID orgId, UUID entityId, Collection<UUID> userIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.MENTIONED_PAGE_FINDING, entityId, userIds.size());
        List<KalkanPage> mentionedPages = List.of();
        // Only a known page with users to check costs a query.
        if (entityId != null && !userIds.isEmpty()) {
            mentionedPages = kalkanPageQueryService.getEntities(orgId, List.of(entityId));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.MENTIONED_PAGE_FOUND, entityId, !mentionedPages.isEmpty());
        return mentionedPages;
    }

    /**
     * The people who may read the mentioned page: candidates with a grant on its root, and owners who
     * may open Kalkan (see the class comment). A page that was not found costs no query.
     */
    private Set<UUID> findPeopleWhoMayRead(UUID orgId, List<KalkanPage> mentionedPages, Collection<UUID> userIds) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.READERS_FINDING, userIds.size(), mentionedPages.size());
        Set<UUID> peopleWhoMayRead = new HashSet<>();
        // A mention has at most one page; a page that is gone has no readers to look up.
        for (KalkanPage mentionedPage : mentionedPages) {
            // An owner reads every page without a grant, but only with access to Kalkan.
            peopleWhoMayRead.addAll(organizationMemberQueryService.findActiveUserIdsByRoles(orgId,
                    KalkanPageConstant.MENTION_READER_ROLES_WITHOUT_GRANT));
            peopleWhoMayRead.retainAll(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.KALKAN, userIds));
            // Everyone else reads through a grant on the root; this query checks Kalkan access itself.
            peopleWhoMayRead.addAll(kalkanPermissionQueryService.findActiveGrantees(orgId,
                    mentionedPage.getAccessRootId(), userIds));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.READERS_FOUND, peopleWhoMayRead.size());
        return peopleWhoMayRead;
    }

    /** Describes each page as a mention target in the given order; a page without a title is left out. */
    private List<MentionTargetSummary> buildPageTargets(List<KalkanPage> pages, Map<UUID, String> firstTitles) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.TARGETS_BUILDING, pages.size(), firstTitles.size());
        List<MentionTargetSummary> pageTargets = new ArrayList<>();
        // Walk the pages, not the titles, because the titles come without an order.
        for (KalkanPage page : pages) {
            String title = firstTitles.get(page.getId());
            // Only a page with a title can be shown.
            if (title != null) {
                String path = KalkanPageConstant.MENTION_TARGET_PATH_PREFIX + page.getId();
                pageTargets.add(new MentionTargetSummary(MentionEntityType.KALKAN_PAGE, page.getId(), title, path));
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.TARGETS_BUILT, pageTargets.size());
        return pageTargets;
    }

    /** The mention target of each page, by page id. */
    private Map<UUID, MentionTargetSummary> buildTargetOfEachPage(List<MentionTargetSummary> pageTargets) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.TARGETS_KEYING, pageTargets.size());
        Map<UUID, MentionTargetSummary> targetOfEachPage = new HashMap<>();
        // Note every target under the page it points at.
        for (MentionTargetSummary pageTarget : pageTargets) {
            targetOfEachPage.put(pageTarget.id(), pageTarget);
        }
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER,
                KalkanPageMentionProviderLogConstant.TARGETS_KEYED, targetOfEachPage.size());
        return targetOfEachPage;
    }
}
