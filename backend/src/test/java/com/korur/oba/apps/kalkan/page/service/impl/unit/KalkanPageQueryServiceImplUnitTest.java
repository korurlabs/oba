package com.korur.oba.apps.kalkan.page.service.impl.unit;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.invocation.Invocation;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Limit;

// 3. Java SDK
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kalkan.core.exception.enums.ExceptionDomainKalkanError;
import com.korur.oba.apps.kalkan.mock_data.KalkanMocks;
import com.korur.oba.apps.kalkan.page.constant.service.KalkanPageServiceLogConstant;
import com.korur.oba.apps.kalkan.page.entity.KalkanPage;
import com.korur.oba.apps.kalkan.page.enums.KalkanLocale;
import com.korur.oba.apps.kalkan.page.mapper.KalkanPageMapper;
import com.korur.oba.apps.kalkan.page.mapper.KalkanPageMapperHelper;
import com.korur.oba.apps.kalkan.page.repository.KalkanPageRepository;
import com.korur.oba.apps.kalkan.page.repository.KalkanPageRevisionRepository;
import com.korur.oba.apps.kalkan.page.repository.KalkanPageTranslationRepository;
import com.korur.oba.apps.kalkan.page.service.impl.KalkanPageQueryServiceImpl;
import com.korur.oba.apps.kalkan.page.dto.projection.KalkanPageTitleProjection;
import com.korur.oba.apps.kalkan.page.dto.projection.KalkanPageTrashProjection;
import com.korur.oba.apps.kalkan.page.dto.response.KalkanPageRecentResponse;
import com.korur.oba.apps.kalkan.page.dto.response.KalkanPageTrashResponse;
import com.korur.oba.apps.kalkan.permission.enums.KalkanLevel;
import com.korur.oba.apps.kalkan.permission.service.KalkanAccessQueryService;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KalkanPageQueryServiceImplUnitTest {

    @Mock
    private KalkanPageRepository kalkanPageRepository;
    @Mock
    private KalkanPageTranslationRepository kalkanPageTranslationRepository;
    @Mock
    private KalkanPageRevisionRepository kalkanPageRevisionRepository;
    @Mock
    private KalkanAccessQueryService kalkanAccessQueryService;
    @Mock
    private KalkanPageMapper kalkanPageMapper;
    @Mock
    private KalkanPageMapperHelper kalkanPageMapperHelper;
    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private KalkanPageQueryServiceImpl service;

    @Nested
    class GetEntityById {

        @Test
        void livePage_isReturnedWithoutAnOrganizationFilterOrLevelCheck() {
            // Arrange
            KalkanPage page = KalkanMocks.root(UUID.randomUUID(), "isms");
            when(kalkanPageRepository.findById(page.getId())).thenReturn(Optional.of(page));

            // Act
            KalkanPage found = service.getEntityById(page.getId());

            // Assert
            assertSame(page, found);
            verifyNoInteractions(kalkanAccessQueryService);
        }

        @Test
        void deletedOrMissingPage_throwsNotFound() {
            // Arrange
            UUID pageId = UUID.randomUUID();
            when(kalkanPageRepository.findById(pageId)).thenReturn(Optional.empty());

            // Act and Assert
            NotFoundException thrown = assertThrows(NotFoundException.class, () -> service.getEntityById(pageId));
            assertEquals(ExceptionDomainKalkanError.NOT_PAGE_FOUND.getCode(), thrown.getErrorCode());
        }
    }

    @Nested
    class GetRevision {

        @Test
        void unknownRevision_throwsRevisionNotFound() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            User user = KalkanMocks.user();
            KalkanPage page = KalkanMocks.root(organizationId, "isms");
            UUID revisionId = UUID.randomUUID();
            when(kalkanPageRepository.findByIdAndOrganizationId(page.getId(), organizationId))
                    .thenReturn(Optional.of(page));
            when(kalkanPageRevisionRepository.findByIdAndPageId(revisionId, page.getId())).thenReturn(Optional.empty());

            // Act and Assert
            NotFoundException thrown = assertThrows(NotFoundException.class,
                    () -> service.getRevision(user, organizationId, page.getId(), revisionId));
            assertEquals(ExceptionDomainKalkanError.NOT_REVISION_FOUND.getCode(), thrown.getErrorCode());
            verify(kalkanAccessQueryService).verifyLevel(organizationId, page, user, KalkanLevel.VIEW);
        }

        @Test
        void levelTooLow_readsNoRevision() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            User user = KalkanMocks.user();
            KalkanPage page = KalkanMocks.root(organizationId, "isms");
            UUID revisionId = UUID.randomUUID();
            when(kalkanPageRepository.findByIdAndOrganizationId(page.getId(), organizationId))
                    .thenReturn(Optional.of(page));
            when(kalkanAccessQueryService.verifyLevel(organizationId, page, user, KalkanLevel.VIEW))
                    .thenThrow(new ForbiddenException(ExceptionDomainKalkanError.SEC_LEVEL_TOO_LOW, Map.of()));

            // Act and Assert
            assertThrows(ForbiddenException.class,
                    () -> service.getRevision(user, organizationId, page.getId(), revisionId));
            verifyNoInteractions(kalkanPageRevisionRepository);
        }
    }

    @Nested
    class GetTrash {

        private KalkanPageTrashProjection trashRow(UUID accessRootId, boolean root) {
            KalkanPageTrashProjection row = mock(KalkanPageTrashProjection.class);
            when(row.getAccessRootId()).thenReturn(accessRootId);
            when(row.getRoot()).thenReturn(root);
            return row;
        }

        @Test
        void rootsBelowEdit_areNotSearched() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            User user = KalkanMocks.user();
            UUID viewRootId = UUID.randomUUID();
            UUID editRootId = UUID.randomUUID();
            when(kalkanPageRepository.findRootIdsIncludingDeleted(organizationId))
                    .thenReturn(List.of(viewRootId, editRootId));
            when(kalkanAccessQueryService.resolveLevels(organizationId, List.of(viewRootId, editRootId), user))
                    .thenReturn(Map.of(viewRootId, KalkanLevel.VIEW, editRootId, KalkanLevel.EDIT));
            when(kalkanPageRepository.findTrash(organizationId, List.of(editRootId))).thenReturn(List.of());

            // Act
            List<KalkanPageTrashResponse> trash = service.getTrash(user, organizationId, null);

            // Assert
            assertTrue(trash.isEmpty());
            verify(kalkanPageRepository).findTrash(organizationId, List.of(editRootId));
        }

        @Test
        void editOnRoot_listsPageBelowButNotTheDeletedRoot() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            User user = KalkanMocks.user();
            UUID rootId = UUID.randomUUID();
            KalkanPageTrashProjection rootRow = trashRow(rootId, true);
            KalkanPageTrashProjection childRow = trashRow(rootId, false);
            KalkanPageTrashResponse childResponse = new KalkanPageTrashResponse(UUID.randomUUID(), null,
                    "isms/controls", Instant.now(), null, 0);
            when(kalkanPageRepository.findRootIdsIncludingDeleted(organizationId)).thenReturn(List.of(rootId));
            when(kalkanAccessQueryService.resolveLevels(organizationId, List.of(rootId), user))
                    .thenReturn(Map.of(rootId, KalkanLevel.EDIT));
            when(kalkanPageRepository.findTrash(organizationId, List.of(rootId)))
                    .thenReturn(List.of(rootRow, childRow));
            when(kalkanPageMapper.toTrashResponse(childRow, null, null)).thenReturn(childResponse);

            // Act
            List<KalkanPageTrashResponse> trash = service.getTrash(user, organizationId, null);

            // Assert
            assertEquals(List.of(childResponse), trash);
            verify(kalkanPageMapper, never()).toTrashResponse(rootRow, null, null);
        }

        @Test
        void manageOnRoot_listsTheDeletedRootAndPagesBelow() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            User user = KalkanMocks.user();
            UUID rootId = UUID.randomUUID();
            KalkanPageTrashProjection rootRow = trashRow(rootId, true);
            KalkanPageTrashProjection childRow = trashRow(rootId, false);
            KalkanPageTrashResponse rootResponse = new KalkanPageTrashResponse(rootId, null, "isms", Instant.now(),
                    null, 1);
            KalkanPageTrashResponse childResponse = new KalkanPageTrashResponse(UUID.randomUUID(), null,
                    "policies/controls", Instant.now(), null, 0);
            when(kalkanPageRepository.findRootIdsIncludingDeleted(organizationId)).thenReturn(List.of(rootId));
            when(kalkanAccessQueryService.resolveLevels(organizationId, List.of(rootId), user))
                    .thenReturn(Map.of(rootId, KalkanLevel.MANAGE));
            when(kalkanPageRepository.findTrash(organizationId, List.of(rootId)))
                    .thenReturn(List.of(rootRow, childRow));
            when(kalkanPageMapper.toTrashResponse(rootRow, null, null)).thenReturn(rootResponse);
            when(kalkanPageMapper.toTrashResponse(childRow, null, null)).thenReturn(childResponse);

            // Act
            List<KalkanPageTrashResponse> trash = service.getTrash(user, organizationId, null);

            // Assert
            assertEquals(List.of(rootResponse, childResponse), trash);
        }

        @Test
        void viewOnly_returnsEmptyWithoutQuery() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            User user = KalkanMocks.user();
            UUID rootId = UUID.randomUUID();
            when(kalkanPageRepository.findRootIdsIncludingDeleted(organizationId)).thenReturn(List.of(rootId));
            when(kalkanAccessQueryService.resolveLevels(organizationId, List.of(rootId), user))
                    .thenReturn(Map.of(rootId, KalkanLevel.VIEW));

            // Act
            List<KalkanPageTrashResponse> trash = service.getTrash(user, organizationId, null);

            // Assert
            assertTrue(trash.isEmpty());
            verify(kalkanPageRepository, never()).findTrash(any(), any());
        }
    }

    @Nested
    class GetRecent {

        @Test
        void noVisibleRoot_returnsEmptyWithoutQuery() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            User user = KalkanMocks.user();
            KalkanPage root = KalkanMocks.root(organizationId, "isms");
            when(kalkanPageRepository.findByOrganizationIdAndParentIsNull(organizationId)).thenReturn(List.of(root));
            when(kalkanAccessQueryService.resolveLevels(organizationId, List.of(root.getId()), user))
                    .thenReturn(Map.of());

            // Act
            List<KalkanPageRecentResponse> recent = service.getRecent(user, organizationId, 20, null);

            // Assert
            assertTrue(recent.isEmpty());
            verify(kalkanPageRepository, never()).findRecent(any(), any(), anyInt());
        }
    }

    @Nested
    @DisplayName("get the live pages of an organization by id")
    class GetEntities {

        @Test
        @DisplayName("Null ids read nothing")
        void nullIds_returnsEmptyWithoutReadingPages() {
            // Arrange
            UUID organizationId = UUID.randomUUID();

            // Act
            List<KalkanPage> pages = service.getEntities(organizationId, null);

            // Assert
            assertTrue(pages.isEmpty());
            verifyNoInteractions(kalkanPageRepository);
        }

        @Test
        @DisplayName("Empty ids read nothing")
        void emptyIds_returnsEmptyWithoutReadingPages() {
            // Arrange
            UUID organizationId = UUID.randomUUID();

            // Act
            List<KalkanPage> pages = service.getEntities(organizationId, List.of());

            // Assert
            assertTrue(pages.isEmpty());
            verifyNoInteractions(kalkanPageRepository);
        }

        @Test
        @DisplayName("The ids are read together with the organization, never one by one")
        void ids_arePassedWithTheOrganizationToTheScopedQuery() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            KalkanPage page = KalkanMocks.root(organizationId, "isms");
            List<UUID> pageIds = List.of(page.getId(), UUID.randomUUID());
            when(kalkanPageRepository.findByOrganizationIdAndIdIn(organizationId, pageIds)).thenReturn(List.of(page));

            // Act
            List<KalkanPage> pages = service.getEntities(organizationId, pageIds);

            // Assert
            assertEquals(List.of(page), pages);
            verify(kalkanPageRepository).findByOrganizationIdAndIdIn(organizationId, pageIds);
            verify(kalkanPageRepository, never()).findById(any());
            verify(kalkanPageRepository, never()).findByIdAndOrganizationId(any(), any());
        }

        @Test
        @DisplayName("The lookup is never routed through the unscoped single page read")
        void ids_neverCallGetEntityById() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            List<UUID> pageIds = List.of(UUID.randomUUID());
            when(kalkanPageRepository.findByOrganizationIdAndIdIn(organizationId, pageIds)).thenReturn(List.of());

            // Act
            KalkanPageQueryServiceImpl spied = org.mockito.Mockito.spy(service);
            List<KalkanPage> pages = spied.getEntities(organizationId, pageIds);

            // Assert
            assertTrue(pages.isEmpty());
            verify(spied, never()).getEntityById(any());
        }

        @Test
        @DisplayName("The lookup is recorded at its start and end with the organization and the count")
        void ids_observesTheStartAndTheEnd() {
            // Arrange
            UUID organizationId = UUID.randomUUID();
            KalkanPage page = KalkanMocks.root(organizationId, "isms");
            List<UUID> pageIds = List.of(page.getId());
            when(kalkanPageRepository.findByOrganizationIdAndIdIn(organizationId, pageIds)).thenReturn(List.of(page));

            // Act
            service.getEntities(organizationId, pageIds);

            // Assert
            verify(loggingService).observe(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(KalkanPageServiceLogConstant.PAGES_FINDING), eq(organizationId));
            verify(loggingService).observe(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(KalkanPageServiceLogConstant.PAGES_FOUND), eq(1), eq(organizationId));
            verify(loggingService, never()).debug(any(LogPrefix.class), any(LogLayer.class), anyString(),
                    any(Object[].class));
        }
    }

    @Nested
    @DisplayName("search the live pages of an organization by title")
    class SearchByTitle {

        private final UUID organizationId = UUID.randomUUID();

        private List<KalkanPage> searchReturnsNothing() {
            return new ArrayList<>();
        }

        @Test
        @DisplayName("Blank text matches nothing and reads nothing")
        void blankText_returnsEmptyWithoutReadingPages() {
            // Arrange
            String blankText = "   \t ";

            // Act
            List<KalkanPage> pages = service.searchByTitle(organizationId, blankText, 10);

            // Assert
            assertTrue(pages.isEmpty());
            verifyNoInteractions(kalkanPageRepository);
        }

        @Test
        @DisplayName("Null text matches nothing and reads nothing")
        void nullText_returnsEmptyWithoutReadingPages() {
            // Act
            List<KalkanPage> pages = service.searchByTitle(organizationId, null, 10);

            // Assert
            assertTrue(pages.isEmpty());
            verifyNoInteractions(kalkanPageRepository);
        }

        @Test
        @DisplayName("Text longer than the title column after stripping matches nothing")
        void textOf201CharactersAfterStrip_returnsEmptyWithoutReadingPages() {
            // Arrange
            String tooLongText = "  " + "a".repeat(201) + "  ";

            // Act
            List<KalkanPage> pages = service.searchByTitle(organizationId, tooLongText, 10);

            // Assert
            assertTrue(pages.isEmpty());
            verifyNoInteractions(kalkanPageRepository);
        }

        @Test
        @DisplayName("Text as long as the title column is still searched")
        void textOf200Characters_reachesTheRepository() {
            // Arrange
            String longestText = "a".repeat(200);
            when(kalkanPageRepository.searchByTitle(eq(organizationId), anyString(), any(Limit.class)))
                    .thenReturn(searchReturnsNothing());

            // Act
            service.searchByTitle(organizationId, longestText, 10);

            // Assert
            verify(kalkanPageRepository).searchByTitle(eq(organizationId), eq("%" + longestText + "%"),
                    any(Limit.class));
        }

        @Test
        @DisplayName("Asking for no pages reads nothing")
        void amountZero_returnsEmptyWithoutReadingPages() {
            // Act
            List<KalkanPage> pages = service.searchByTitle(organizationId, "isms", 0);

            // Assert
            assertTrue(pages.isEmpty());
            verifyNoInteractions(kalkanPageRepository);
        }

        @Test
        @DisplayName("Percent, underscore and backslash match themselves, after strip and lowercase")
        void textWithLikeCharacters_isStrippedLowercasedAndEscaped() {
            // Arrange
            ArgumentCaptor<String> patternCaptor = ArgumentCaptor.forClass(String.class);
            when(kalkanPageRepository.searchByTitle(eq(organizationId), patternCaptor.capture(), any(Limit.class)))
                    .thenReturn(searchReturnsNothing());

            // Act
            service.searchByTitle(organizationId, "  A%B_C\\D  ", 10);

            // Assert
            assertEquals("%a\\%b\\_c\\\\d%", patternCaptor.getValue());
        }

        @Test
        @DisplayName("Asking for more than the cap is cut to 50 pages")
        void amount80_isCutToTheCapOf50() {
            // Arrange
            when(kalkanPageRepository.searchByTitle(eq(organizationId), anyString(), any(Limit.class)))
                    .thenReturn(searchReturnsNothing());

            // Act
            service.searchByTitle(organizationId, "isms", 80);

            // Assert
            verify(kalkanPageRepository).searchByTitle(organizationId, "%isms%", Limit.of(50));
        }

        @Test
        @DisplayName("The matching pages are returned as the repository ordered them")
        void matchingPages_areReturned() {
            // Arrange
            KalkanPage page = KalkanMocks.root(organizationId, "isms");
            when(kalkanPageRepository.searchByTitle(organizationId, "%isms%", Limit.of(5)))
                    .thenReturn(List.of(page));

            // Act
            List<KalkanPage> pages = service.searchByTitle(organizationId, "isms", 5);

            // Assert
            assertEquals(List.of(page), pages);
        }

        @Test
        @DisplayName("The search text reaches no log call")
        void search_neverLogsTheSearchText() {
            // Arrange
            when(kalkanPageRepository.searchByTitle(eq(organizationId), anyString(), any(Limit.class)))
                    .thenReturn(searchReturnsNothing());

            // Act
            service.searchByTitle(organizationId, "secretneedle", 10);

            // Assert: every value passed to the logger is collected, lowercased.
            List<String> loggedValues = new ArrayList<>();
            for (Invocation invocation : mockingDetails(loggingService).getInvocations()) {
                for (Object argument : invocation.getArguments()) {
                    loggedValues.add(String.valueOf(argument).toLowerCase());
                }
            }
            assertFalse(loggedValues.isEmpty());
            for (String loggedValue : loggedValues) {
                assertFalse(loggedValue.contains("secretneedle"));
            }
        }

        @Test
        @DisplayName("The search is recorded at its start and end, never at trace level")
        void search_observesTheStartAndTheEnd() {
            // Arrange
            KalkanPage page = KalkanMocks.root(organizationId, "isms");
            when(kalkanPageRepository.searchByTitle(organizationId, "%isms%", Limit.of(7)))
                    .thenReturn(List.of(page));

            // Act
            service.searchByTitle(organizationId, "isms", 7);

            // Assert
            verify(loggingService).observe(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(KalkanPageServiceLogConstant.TITLE_SEARCHING), eq(organizationId), eq(7));
            verify(loggingService).observe(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(KalkanPageServiceLogConstant.TITLE_SEARCHED), eq(organizationId), eq(1));
            verify(loggingService, never()).debug(any(LogPrefix.class), any(LogLayer.class), anyString(),
                    any(Object[].class));
        }
    }

    @Nested
    @DisplayName("get the first title of loaded pages")
    class GetFirstTitles {

        private final UUID organizationId = UUID.randomUUID();

        @Test
        @DisplayName("Null pages read nothing")
        void nullPages_returnsEmptyWithoutReadingTitles() {
            // Act: the titles are asked for without a list of pages.
            Map<UUID, String> firstTitles = service.getFirstTitles(null);

            // Assert: there are no titles, and the stored titles were never read.
            assertTrue(firstTitles.isEmpty());
            verifyNoInteractions(kalkanPageTranslationRepository);
        }

        @Test
        @DisplayName("Empty pages read nothing")
        void emptyPages_returnsEmptyWithoutReadingTitles() {
            // Act: the titles of no pages are asked for.
            Map<UUID, String> firstTitles = service.getFirstTitles(List.of());

            // Assert: there are no titles, and the stored titles were never read.
            assertTrue(firstTitles.isEmpty());
            verifyNoInteractions(kalkanPageTranslationRepository);
        }

        @Test
        @DisplayName("The titles of several pages are read in one query and taken without a requested language")
        void severalPages_readTheirFirstTitlesInOneQuery() {
            // Arrange
            // A root page has a subpage.
            KalkanPage root = KalkanMocks.root(organizationId, "isms");
            KalkanPage child = KalkanMocks.child(root, "controls");
            // The root page has a Turkish and an English title, the subpage only an English one.
            List<KalkanPageTitleProjection> titleRows = List.of(mock(KalkanPageTitleProjection.class));
            Map<KalkanLocale, String> rootTitles = Map.of(KalkanLocale.TR, "BGYS", KalkanLocale.EN, "ISMS");
            Map<KalkanLocale, String> childTitles = Map.of(KalkanLocale.EN, "Controls");
            when(kalkanPageTranslationRepository.findTitles(List.of(root.getId(), child.getId())))
                    .thenReturn(titleRows);
            when(kalkanPageMapperHelper.titlesByPage(titleRows))
                    .thenReturn(Map.of(root.getId(), rootTitles, child.getId(), childTitles));
            // Without a requested language, the root page gets its Turkish title and the subpage its English one.
            when(kalkanPageMapperHelper.titleIn(rootTitles, null)).thenReturn("BGYS");
            when(kalkanPageMapperHelper.titleIn(childTitles, null)).thenReturn("Controls");

            // Act: the first titles of both pages are asked for.
            Map<UUID, String> firstTitles = service.getFirstTitles(List.of(root, child));

            // Assert: each page has its own first title, and the stored titles were read once for both pages.
            assertEquals(Map.of(root.getId(), "BGYS", child.getId(), "Controls"), firstTitles);
            verify(kalkanPageTranslationRepository).findTitles(any());
        }

        @Test
        @DisplayName("A page without a live title is left out")
        void pageWithoutTitle_isAbsent() {
            // Arrange
            // The organization has two root pages.
            KalkanPage titledPage = KalkanMocks.root(organizationId, "isms");
            KalkanPage untitledPage = KalkanMocks.root(organizationId, "policies");
            // Only the first page has a live title, in English.
            Map<KalkanLocale, String> titles = Map.of(KalkanLocale.EN, "ISMS");
            when(kalkanPageTranslationRepository.findTitles(List.of(titledPage.getId(), untitledPage.getId())))
                    .thenReturn(List.of());
            when(kalkanPageMapperHelper.titlesByPage(List.of())).thenReturn(Map.of(titledPage.getId(), titles));
            // Without a requested language, that page gets its English title.
            when(kalkanPageMapperHelper.titleIn(titles, null)).thenReturn("ISMS");

            // Act: the first titles of both pages are asked for.
            Map<UUID, String> firstTitles = service.getFirstTitles(List.of(titledPage, untitledPage));

            // Assert: only the page with a title is in the answer.
            assertEquals(Map.of(titledPage.getId(), "ISMS"), firstTitles);
        }
    }
}
