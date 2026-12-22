package com.korur.oba.apps.kalkan.page.service.impl;

// 1. Framework-level
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kalkan.core.exception.enums.ExceptionDomainKalkanError;
import com.korur.oba.apps.kalkan.page.constant.KalkanPageConstant;
import com.korur.oba.apps.kalkan.page.constant.service.KalkanPageServiceLogConstant;
import com.korur.oba.apps.kalkan.page.dto.projection.KalkanPageRecentProjection;
import com.korur.oba.apps.kalkan.page.dto.projection.KalkanPageRevisionListProjection;
import com.korur.oba.apps.kalkan.page.dto.projection.KalkanPageTrashProjection;
import com.korur.oba.apps.kalkan.page.dto.projection.KalkanPageTreeProjection;
import com.korur.oba.apps.kalkan.page.dto.response.KalkanPageDetailResponse;
import com.korur.oba.apps.kalkan.page.dto.response.KalkanPageListResponse;
import com.korur.oba.apps.kalkan.page.dto.response.KalkanPageRecentResponse;
import com.korur.oba.apps.kalkan.page.dto.response.KalkanPageRevisionDetailResponse;
import com.korur.oba.apps.kalkan.page.dto.response.KalkanPageRevisionListResponse;
import com.korur.oba.apps.kalkan.page.dto.response.KalkanPageTrashResponse;
import com.korur.oba.apps.kalkan.page.dto.response.embedded.KalkanPageTranslationEmbeddedResponse;
import com.korur.oba.apps.kalkan.page.entity.KalkanPage;
import com.korur.oba.apps.kalkan.page.entity.KalkanPageRevision;
import com.korur.oba.apps.kalkan.page.entity.KalkanPageTranslation;
import com.korur.oba.apps.kalkan.page.enums.KalkanLocale;
import com.korur.oba.apps.kalkan.page.mapper.KalkanPageMapper;
import com.korur.oba.apps.kalkan.page.mapper.KalkanPageMapperHelper;
import com.korur.oba.apps.kalkan.page.repository.KalkanPageRepository;
import com.korur.oba.apps.kalkan.page.repository.KalkanPageRevisionRepository;
import com.korur.oba.apps.kalkan.page.repository.KalkanPageTranslationRepository;
import com.korur.oba.apps.kalkan.page.service.KalkanPageQueryService;
import com.korur.oba.apps.kalkan.permission.enums.KalkanLevel;
import com.korur.oba.apps.kalkan.permission.service.KalkanAccessQueryService;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * The {@link KalkanPageQueryService} implementation.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class KalkanPageQueryServiceImpl implements KalkanPageQueryService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(KalkanPageQueryServiceImpl.class);

    private final KalkanPageRepository kalkanPageRepository;
    private final KalkanPageTranslationRepository kalkanPageTranslationRepository;
    private final KalkanPageRevisionRepository kalkanPageRevisionRepository;
    private final KalkanAccessQueryService kalkanAccessQueryService;
    private final KalkanPageMapper kalkanPageMapper;
    private final KalkanPageMapperHelper kalkanPageMapperHelper;
    private final LoggingService loggingService;

    @Override
    public KalkanPage getEntity(UUID organizationId, UUID pageId) {
        return kalkanPageRepository.findByIdAndOrganizationId(pageId, organizationId)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.PAGE_NOT_FOUND,
                            pageId, organizationId);
                    return new NotFoundException(ExceptionDomainKalkanError.NOT_PAGE_FOUND,
                            Map.of(KalkanPageConstant.FIELD_PAGE_ID, pageId.toString()));
                });
    }

    @Override
    public KalkanPage getEntityById(UUID pageId) {
        return kalkanPageRepository.findById(pageId)
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.PAGE_NOT_FOUND_BY_ID,
                            pageId);
                    return new NotFoundException(ExceptionDomainKalkanError.NOT_PAGE_FOUND,
                            Map.of(KalkanPageConstant.FIELD_PAGE_ID, pageId.toString()));
                });
    }

    @Override
    public List<KalkanPage> getEntities(UUID organizationId, Collection<UUID> pageIds) {
        // Record which organization the lookup by id is scoped to.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.PAGES_FINDING,
                organizationId);
        // Read the requested pages that are live and belong to the organization.
        List<KalkanPage> pagesOfTheOrganization = findPagesOfTheOrganization(organizationId, pageIds);
        // Record how many pages of the organization were found.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.PAGES_FOUND,
                pagesOfTheOrganization.size(), organizationId);
        return pagesOfTheOrganization;
    }

    @Override
    public List<KalkanPage> searchByTitle(UUID organizationId, String search, int amount) {
        // Record which organization searches and how many pages were asked for; the text stays out of the log.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.TITLE_SEARCHING,
                organizationId, amount);
        // Turn the text into a LIKE pattern that matches anywhere, with its own wildcards escaped.
        String titlePattern = buildTitlePattern(search);
        // Read the most recently changed pages of the organization with a matching title.
        List<KalkanPage> pagesMatchingTheTitle = findPagesMatchingTheTitle(organizationId, titlePattern, amount);
        // Record how many pages matched.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.TITLE_SEARCHED,
                organizationId, pagesMatchingTheTitle.size());
        return pagesMatchingTheTitle;
    }

    @Override
    public Map<UUID, String> getFirstTitles(Collection<KalkanPage> pages) {
        // Record the start of the lookup; the titles themselves stay out of the log.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.FIRST_TITLES_FINDING);
        // Read the titles of all pages together, in every language they are written in.
        Map<UUID, Map<KalkanLocale, String>> titlesOfEachPage = findTitlesOfEachPage(pages);
        // Keep one title per page, so a page has the same name for every reader.
        Map<UUID, String> firstTitles = buildFirstTitles(titlesOfEachPage);
        // Record how many pages have a title.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.FIRST_TITLES_FOUND,
                firstTitles.size());
        return firstTitles;
    }

    /** The requested pages that are live and belong to the organization. */
    private List<KalkanPage> findPagesOfTheOrganization(UUID organizationId, Collection<UUID> pageIds) {
        // An empty IN list is not valid SQL everywhere, and there is nothing to read.
        if (pageIds == null || pageIds.isEmpty()) {
            return new ArrayList<>();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.PAGES_SELECTING,
                organizationId, pageIds.size());
        // The organization filter drops foreign ids; the soft-delete filter drops deleted pages.
        List<KalkanPage> pages = kalkanPageRepository.findByOrganizationIdAndIdIn(organizationId, pageIds);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.PAGES_SELECTED,
                pages.size(), organizationId);
        return pages;
    }

    /** The lower case LIKE pattern of the search text; null when the text can match no title. */
    private String buildTitlePattern(String search) {
        // Blank text would match every page, so it matches nothing instead.
        if (search == null || search.isBlank()) {
            return null;
        }
        String strippedSearch = search.strip();
        // No title is longer than its column, so a longer text matches nothing.
        if (strippedSearch.length() > KalkanPageConstant.TITLE_SEARCH_MAX_LENGTH) {
            return null;
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.TITLE_PATTERN_BUILDING);
        // A percent, underscore or backslash typed by the user matches itself, not any text.
        String escapedSearch = strippedSearch.toLowerCase(Locale.ROOT)
                .replaceAll(KalkanPageConstant.LIKE_SPECIAL_CHARACTERS_PATTERN,
                        KalkanPageConstant.LIKE_ESCAPED_REPLACEMENT);
        String titlePattern = KalkanPageConstant.LIKE_WILDCARD + escapedSearch + KalkanPageConstant.LIKE_WILDCARD;
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.TITLE_PATTERN_BUILT);
        return titlePattern;
    }

    /** The most recently changed pages of the organization whose title matches the pattern. */
    private List<KalkanPage> findPagesMatchingTheTitle(UUID organizationId, String titlePattern, int amount) {
        // A search for no pages is asked for nothing, so the pages are not read.
        if (amount < 1) {
            return new ArrayList<>();
        }
        // Text that can match no title reads nothing.
        if (titlePattern == null) {
            return new ArrayList<>();
        }
        // The cap keeps one search a bounded query, whatever the caller asks for.
        int cappedAmount = Math.min(amount, KalkanPageConstant.TITLE_SEARCH_MAX_AMOUNT);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.TITLE_PAGES_SELECTING,
                organizationId, cappedAmount);
        List<KalkanPage> pages = kalkanPageRepository.searchByTitle(organizationId, titlePattern,
                Limit.of(cappedAmount));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.TITLE_PAGES_SELECTED,
                pages.size(), organizationId);
        return pages;
    }

    /** The live titles of each page by language; a page without one is left out. */
    private Map<UUID, Map<KalkanLocale, String>> findTitlesOfEachPage(Collection<KalkanPage> pages) {
        // An empty IN list is not valid SQL everywhere, and there is nothing to read.
        if (pages == null || pages.isEmpty()) {
            return new HashMap<>();
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.TITLES_SELECTING,
                pages.size());
        List<UUID> pageIds = new ArrayList<>(pages.size());
        // Collect every page first, so all titles come from one query.
        for (KalkanPage page : pages) {
            pageIds.add(page.getId());
        }
        Map<UUID, Map<KalkanLocale, String>> titlesOfEachPage = kalkanPageMapperHelper.titlesByPage(
                kalkanPageTranslationRepository.findTitles(pageIds));
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.TITLES_SELECTED,
                titlesOfEachPage.size());
        return titlesOfEachPage;
    }

    /** The first title of each page in language order. */
    private Map<UUID, String> buildFirstTitles(Map<UUID, Map<KalkanLocale, String>> titlesOfEachPage) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.FIRST_TITLES_BUILDING,
                titlesOfEachPage.size());
        Map<UUID, String> firstTitles = new HashMap<>();
        // Look at every page that has a title.
        for (Map.Entry<UUID, Map<KalkanLocale, String>> titlesOfPage : titlesOfEachPage.entrySet()) {
            // No language is asked for, which selects the first title in language order.
            firstTitles.put(titlesOfPage.getKey(), kalkanPageMapperHelper.titleIn(titlesOfPage.getValue(), null));
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.FIRST_TITLES_BUILT,
                firstTitles.size());
        return firstTitles;
    }

    @Override
    public List<KalkanPageListResponse> getTree(User user, UUID organizationId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.LISTING_TREE,
                organizationId, user.getId());
        List<UUID> rootIds = kalkanPageRepository.findByOrganizationIdAndParentIsNull(organizationId).stream()
                .map(KalkanPage::getId)
                .toList();
        if (rootIds.isEmpty()) {
            return List.of();
        }
        Map<UUID, KalkanLevel> levels = kalkanAccessQueryService.resolveLevels(organizationId, rootIds, user);
        if (levels.isEmpty()) {
            return List.of();
        }
        List<KalkanPageTreeProjection> rows = kalkanPageRepository.findTree(organizationId, levels.keySet());
        Map<UUID, Map<KalkanLocale, String>> titles = kalkanPageMapperHelper.titlesByPage(
                kalkanPageTranslationRepository.findTitles(rows.stream().map(KalkanPageTreeProjection::getId).toList()));
        List<KalkanPageListResponse> responses = new ArrayList<>(rows.size());
        for (KalkanPageTreeProjection row : rows) {
            // Only a root carries the level: every page below inherits it.
            KalkanLevel level = row.getParentId() == null ? levels.get(row.getId()) : null;
            responses.add(kalkanPageMapper.toListResponse(row,
                    titles.getOrDefault(row.getId(), new EnumMap<>(KalkanLocale.class)), level));
        }
        return responses;
    }

    @Override
    public KalkanPageDetailResponse getPage(User user, UUID organizationId, UUID pageId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.READING_PAGE,
                pageId, organizationId);
        KalkanPage page = getEntity(organizationId, pageId);
        KalkanLevel level = kalkanAccessQueryService.verifyLevel(organizationId, page, user, KalkanLevel.VIEW);
        return toDetailResponse(page, level);
    }

    @Override
    public List<KalkanPageRevisionListResponse> getRevisions(User user, UUID organizationId, UUID pageId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.LISTING_REVISIONS,
                pageId, organizationId);
        KalkanPage page = getEntity(organizationId, pageId);
        kalkanAccessQueryService.verifyLevel(organizationId, page, user, KalkanLevel.VIEW);
        List<KalkanPageRevisionListProjection> rows = kalkanPageRevisionRepository.findListByPageId(page.getId());
        Map<UUID, String> names = kalkanPageMapperHelper.displayNames(
                rows.stream().map(KalkanPageRevisionListProjection::getCreatedById).toList());
        return rows.stream()
                .map(row -> kalkanPageMapper.toRevisionListResponse(row, names.get(row.getCreatedById())))
                .toList();
    }

    @Override
    public KalkanPageRevisionDetailResponse getRevision(User user, UUID organizationId, UUID pageId,
                                                        UUID revisionId) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.READING_REVISION,
                revisionId, pageId, organizationId);
        KalkanPage page = getEntity(organizationId, pageId);
        // The level comes first, so a revision of a hidden page answers the page's 404.
        kalkanAccessQueryService.verifyLevel(organizationId, page, user, KalkanLevel.VIEW);
        KalkanPageRevision revision = kalkanPageRevisionRepository.findByIdAndPageId(revisionId, page.getId())
                .orElseThrow(() -> {
                    loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.REVISION_NOT_FOUND,
                            revisionId, pageId, organizationId);
                    return new NotFoundException(ExceptionDomainKalkanError.NOT_REVISION_FOUND,
                            Map.of(KalkanPageConstant.FIELD_PAGE_ID, pageId.toString(),
                                    KalkanPageConstant.FIELD_REVISION_ID, revisionId.toString()));
                });
        String name = kalkanPageMapperHelper.displayNames(List.of(revision.getCreatedById()))
                .get(revision.getCreatedById());
        return kalkanPageMapper.toRevisionDetailResponse(revision, name);
    }

    @Override
    public List<KalkanPageTrashResponse> getTrash(User user, UUID organizationId, KalkanLocale locale) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.LISTING_TRASH,
                organizationId, user.getId());
        List<UUID> rootIds = kalkanPageRepository.findRootIdsIncludingDeleted(organizationId);
        if (rootIds.isEmpty()) {
            return List.of();
        }
        // The trash lists exactly what the caller may restore, by the level restorePage checks: a
        // non-root page needs the lower level, so only roots reaching it are searched and a deleted
        // root is then kept only for its managers.
        Map<UUID, KalkanLevel> levels = kalkanAccessQueryService.resolveLevels(organizationId, rootIds, user);
        List<UUID> searchedRootIds = levels.entrySet().stream()
                .filter(entry -> entry.getValue().isAtLeast(KalkanLevel.minimumToDelete(false)))
                .map(Map.Entry::getKey)
                .toList();
        if (searchedRootIds.isEmpty()) {
            return List.of();
        }
        List<KalkanPageTrashProjection> rows = kalkanPageRepository.findTrash(organizationId, searchedRootIds)
                .stream()
                .filter(row -> levels.get(row.getAccessRootId())
                        .isAtLeast(KalkanLevel.minimumToDelete(Boolean.TRUE.equals(row.getRoot()))))
                .toList();
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<UUID, Map<KalkanLocale, String>> titles = kalkanPageMapperHelper.titlesByPage(
                kalkanPageTranslationRepository.findDeletedTitles(
                        rows.stream().map(KalkanPageTrashProjection::getId).toList()));
        Map<UUID, String> names = kalkanPageMapperHelper.displayNames(
                rows.stream().map(KalkanPageTrashProjection::getDeletedById).toList());
        List<KalkanPageTrashResponse> responses = new ArrayList<>(rows.size());
        for (KalkanPageTrashProjection row : rows) {
            responses.add(kalkanPageMapper.toTrashResponse(row,
                    kalkanPageMapperHelper.titleIn(titles.get(row.getId()), locale),
                    names.get(row.getDeletedById())));
        }
        return responses;
    }

    @Override
    public List<KalkanPageRecentResponse> getRecent(User user, UUID organizationId, int limit, KalkanLocale locale) {
        loggingService.debug(LOG_PREFIX, LogLayer.SERVICE, KalkanPageServiceLogConstant.LISTING_RECENT,
                limit, organizationId, user.getId());
        List<UUID> rootIds = kalkanPageRepository.findByOrganizationIdAndParentIsNull(organizationId).stream()
                .map(KalkanPage::getId)
                .toList();
        if (rootIds.isEmpty()) {
            return List.of();
        }
        Map<UUID, KalkanLevel> levels = kalkanAccessQueryService.resolveLevels(organizationId, rootIds, user);
        if (levels.isEmpty()) {
            return List.of();
        }
        List<KalkanPageRecentProjection> rows = kalkanPageRepository.findRecent(organizationId, levels.keySet(),
                limit);
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<UUID, Map<KalkanLocale, String>> titles = kalkanPageMapperHelper.titlesByPage(
                kalkanPageTranslationRepository.findTitles(
                        rows.stream().map(KalkanPageRecentProjection::getId).toList()));
        Map<UUID, String> names = kalkanPageMapperHelper.displayNames(
                rows.stream().map(KalkanPageRecentProjection::getUpdatedById).toList());
        List<KalkanPageRecentResponse> responses = new ArrayList<>(rows.size());
        for (KalkanPageRecentProjection row : rows) {
            responses.add(kalkanPageMapper.toRecentResponse(row,
                    kalkanPageMapperHelper.titleIn(titles.get(row.getId()), locale),
                    names.get(row.getUpdatedById())));
        }
        return responses;
    }

    @Override
    public KalkanPageDetailResponse toDetailResponse(KalkanPage page, KalkanLevel level) {
        List<KalkanPageTranslation> translations = kalkanPageTranslationRepository
                .findByPage_IdOrderByLocaleAsc(page.getId());
        Map<UUID, String> names = kalkanPageMapperHelper.displayNames(
                translations.stream().map(KalkanPageTranslation::getUpdatedById).toList());
        List<KalkanPageTranslationEmbeddedResponse> embedded = translations.stream()
                .map(translation -> kalkanPageMapper.toTranslationEmbeddedResponse(translation,
                        names.get(translation.getUpdatedById())))
                .toList();
        return kalkanPageMapper.toDetailResponse(page, kalkanPageMapperHelper.pathOf(page), level, embedded);
    }
}
