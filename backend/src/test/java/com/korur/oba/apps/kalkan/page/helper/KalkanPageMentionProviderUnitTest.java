package com.korur.oba.apps.kalkan.page.helper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kalkan.mock_data.KalkanMocks;
import com.korur.oba.apps.kalkan.page.entity.KalkanPage;
import com.korur.oba.apps.kalkan.page.service.KalkanPageQueryService;
import com.korur.oba.apps.kalkan.permission.enums.KalkanLevel;
import com.korur.oba.apps.kalkan.permission.service.KalkanAccessQueryService;
import com.korur.oba.apps.kalkan.permission.service.KalkanPermissionQueryService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.mention.dto.internal.MentionTargetSummary;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Purpose:
 * Pins who may find, read and be told about a Kalkan page through a mention, and what a page target looks like.
 *
 * Bigger picture:
 * A page is readable only with a level on its root, so a page must never show up for a user without
 * one, for a user who may not open Kalkan, or in a log line.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Kalkan pages as mention targets")
class KalkanPageMentionProviderUnitTest {

    // The organization whose pages every test reads.
    private final UUID orgId = UUID.randomUUID();

    // The active user who searches or reads in most tests.
    private final User user = KalkanMocks.user();

    @Mock
    private KalkanPageQueryService kalkanPageQueryService;

    @Mock
    private KalkanAccessQueryService kalkanAccessQueryService;

    @Mock
    private KalkanPermissionQueryService kalkanPermissionQueryService;

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private LoggingService loggingService;

    @InjectMocks
    private KalkanPageMentionProvider provider;

    // The reasons for which a user finds no page.
    enum Refusal { MISSING_USER, DISABLED_ACCOUNT, WITHOUT_KALKAN_ACCESS }

    @Nested
    @DisplayName("type")
    class Type {

        @Test
        @DisplayName("The provider finds Kalkan pages")
        void always_returnsKalkanPage() {
            // Act: the provider is asked which kind of target it finds.
            MentionEntityType type = provider.type();

            // Assert: it answers Kalkan pages.
            assertThat(type).isEqualTo(MentionEntityType.KALKAN_PAGE);
        }
    }

    @Nested
    @DisplayName("search pages as mention targets")
    class Search {

        @Test
        @DisplayName("A reader gets each titled page with its title and address, in the order read; untitled ones not")
        void readablePages_becomeTargetsInTheOrderRead() {
            // Arrange: the user may open Kalkan and three readable pages match; the middle one has no title.
            KalkanPage first = aRoot("first");
            KalkanPage untitled = aRoot("untitled");
            KalkanPage second = aRoot("second");
            List<KalkanPage> pages = List.of(first, untitled, second);
            givenReaderFindsReadablePages("road", pages);
            when(kalkanPageQueryService.getFirstTitles(pages))
                    .thenReturn(Map.of(first.getId(), "Roadmap", second.getId(), "Road rules"));

            // Act: the picker searches for "road" with room for ten targets.
            List<MentionTargetSummary> targets = provider.search(user, orgId, "road", 10);

            // Assert: each titled page carries type, id, title and address, in the order read.
            assertThat(targets).containsExactly(aTarget(first, "Roadmap"), aTarget(second, "Road rules"));
        }

        @Test
        @DisplayName("Pages without a level are left out before the cut, so they take no place in the list")
        void pagesWithoutLevel_areLeftOutBeforeTheCut() {
            // Arrange: the two newest matches get no level (not answered, empty), an older one is readable.
            givenKalkanReader();
            KalkanPage unanswered = aRoot("unanswered");
            KalkanPage emptyLevel = aRoot("empty");
            KalkanPage readable = aRoot("readable");
            when(kalkanPageQueryService.searchByTitle(orgId, "road", 50))
                    .thenReturn(List.of(unanswered, emptyLevel, readable));
            Map<UUID, KalkanLevel> levels = new HashMap<>();
            levels.put(emptyLevel.getId(), null);
            levels.put(readable.getId(), KalkanLevel.MANAGE);
            when(kalkanAccessQueryService.resolveLevels(orgId,
                    Set.of(unanswered.getId(), emptyLevel.getId(), readable.getId()), user)).thenReturn(levels);
            // Only the readable page has its title read.
            when(kalkanPageQueryService.getFirstTitles(List.of(readable)))
                    .thenReturn(Map.of(readable.getId(), "Roadmap"));

            // Act: the picker searches with room for one target.
            List<MentionTargetSummary> targets = provider.search(user, orgId, "road", 1);

            // Assert: the readable page fills the one place.
            assertThat(targets).containsExactly(aTarget(readable, "Roadmap"));
        }

        @ParameterizedTest(name = "amount {0} gives {1} targets")
        @CsvSource({"3, 3", "1000, 20"})
        @DisplayName("Fifty candidates are read and the result is cut to the amount, and never above twenty")
        void manyMatches_areCutToTheAmountAndTheMaximum(int amount, int expectedCount) {
            // Arrange: Fifty readable pages match a read of at most fifty.
            List<KalkanPage> pages = new ArrayList<>();
            for (int number = 0; number < 50; number++) {
                pages.add(aRoot("page-" + number));
            }
            givenReaderFindsReadablePages("road", pages);
            // Titles are read for the first pages only.
            List<KalkanPage> keptPages = pages.subList(0, expectedCount);
            Map<UUID, String> titles = new HashMap<>();
            for (KalkanPage page : keptPages) {
                titles.put(page.getId(), "Roadmap");
            }
            when(kalkanPageQueryService.getFirstTitles(keptPages)).thenReturn(titles);

            // Act: the picker asks for the amount.
            List<MentionTargetSummary> targets = provider.search(user, orgId, "road", amount);

            // Assert: the expected number of targets comes back, starting with the last changed page.
            assertThat(targets).hasSize(expectedCount);
            assertThat(targets.getFirst().id()).isEqualTo(pages.getFirst().getId());
        }

        @ParameterizedTest
        @ValueSource(ints = {0, -1})
        @DisplayName("An amount below one returns nothing and reads no page")
        void amountBelowOne_readsNoPage(int amount) {
            // Act: the picker searches with room for no target.
            List<MentionTargetSummary> targets = provider.search(user, orgId, "road", amount);

            // Assert: nothing comes back, and neither access nor pages are read.
            assertThat(targets).isEmpty();
            verifyNoPageWasRead();
            verifyNoInteractions(appAccessQueryService);
        }

        @ParameterizedTest
        @EnumSource(Refusal.class)
        @DisplayName("A missing user, a disabled account or no Kalkan access finds nothing and reads no page")
        void refusedUser_findsNothing(Refusal refusal) {
            // Act: a user refused for one of the three reasons searches.
            List<MentionTargetSummary> targets = provider.search(aRefusedUser(refusal), orgId, "road", 10);

            // Assert: nothing comes back and no page is read.
            assertThat(targets).isEmpty();
            verifyNoPageWasRead();
        }

        @Test
        @DisplayName("No log line carries the search text or a page title")
        void logLines_neverCarryTheSearchTextOrTitles() {
            // Arrange: A reader finds a page whose title differs from the search text.
            KalkanPage page = aRoot("page");
            givenReaderFindsReadablePages("zorbquill", List.of(page));
            when(kalkanPageQueryService.getFirstTitles(List.of(page))).thenReturn(Map.of(page.getId(), "Merger"));

            // Act: the picker searches for a distinctive text.
            provider.search(user, orgId, "zorbquill", 5);

            // Assert: nothing given to the logger, lowercased, holds the text or the title.
            String loggedCalls = mockingDetails(loggingService).getInvocations().toString().toLowerCase();
            assertThat(loggedCalls).contains("targets").doesNotContain("zorbquill", "merger");
        }
    }

    @Nested
    @DisplayName("resolve mentioned pages")
    class ResolveReadable {

        @Test
        @DisplayName("Readable pages resolve by id, and an id outside the organization is never asked about as a root")
        void readablePages_resolveById() {
            // Arrange: the organization has two of three asked pages, and the user has a level on one.
            givenKalkanReader();
            KalkanPage readable = aRoot("readable");
            KalkanPage hidden = aRoot("hidden");
            List<UUID> ids = List.of(readable.getId(), hidden.getId(), UUID.randomUUID());
            when(kalkanPageQueryService.getEntities(orgId, ids)).thenReturn(List.of(readable, hidden));
            // Only the roots of the pages read are answered, so the third id cannot be among them.
            when(kalkanAccessQueryService.resolveLevels(orgId, Set.of(readable.getId(), hidden.getId()), user))
                    .thenReturn(Map.of(readable.getId(), KalkanLevel.EDIT));
            when(kalkanPageQueryService.getFirstTitles(List.of(readable)))
                    .thenReturn(Map.of(readable.getId(), "Roadmap"));

            // Act: the three ids are resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(user, orgId, ids);

            // Assert: only the readable page resolves.
            assertThat(targets).containsExactly(Map.entry(readable.getId(), aTarget(readable, "Roadmap")));
        }

        @Test
        @DisplayName("Subpages are checked on their root, which is asked about once")
        void subpages_areCheckedOnTheirSharedRoot() {
            // Arrange: The user may open Kalkan and asks for two subpages of one root.
            givenKalkanReader();
            KalkanPage root = aRoot("root");
            KalkanPage child = KalkanMocks.child(root, "child");
            KalkanPage grandchild = KalkanMocks.child(child, "grandchild");
            List<UUID> ids = List.of(child.getId(), grandchild.getId());
            List<KalkanPage> pages = List.of(child, grandchild);
            when(kalkanPageQueryService.getEntities(orgId, ids)).thenReturn(pages);
            // The level is answered for the root alone.
            when(kalkanAccessQueryService.resolveLevels(orgId, Set.of(root.getId()), user))
                    .thenReturn(Map.of(root.getId(), KalkanLevel.VIEW));
            when(kalkanPageQueryService.getFirstTitles(pages))
                    .thenReturn(Map.of(child.getId(), "Child", grandchild.getId(), "Grandchild"));

            // Act: both subpages are resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(user, orgId, ids);

            // Assert: the grant on the root opens both.
            assertThat(targets).containsOnlyKeys(child.getId(), grandchild.getId());
        }

        @Test
        @DisplayName("No ids read no page")
        void emptyIds_readsNoPage() {
            // Act: nothing is resolved.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(user, orgId, List.of());

            // Assert: nothing resolves, and neither access nor pages are read.
            assertThat(targets).isEmpty();
            verifyNoPageWasRead();
            verifyNoInteractions(appAccessQueryService);
        }

        @ParameterizedTest
        @EnumSource(Refusal.class)
        @DisplayName("A missing user, a disabled account or no Kalkan access resolves nothing and reads no page")
        void refusedUser_resolvesNothing(Refusal refusal) {
            // Act: a user refused for one of the three reasons resolves a page.
            Map<UUID, MentionTargetSummary> targets = provider.resolveReadable(aRefusedUser(refusal), orgId,
                    List.of(UUID.randomUUID()));

            // Assert: nothing comes back and no page is read.
            assertThat(targets).isEmpty();
            verifyNoPageWasRead();
        }
    }

    @Nested
    @DisplayName("filter the users who may read a page mention")
    class FilterReaders {

        @Test
        @DisplayName("Grantees and owners with Kalkan access are kept once, in the given order; no other owner is")
        void granteesAndOwners_areKeptInGivenOrder() {
            // Arrange: a subpage is mentioned to two grantees (one twice), a stranger and two owners.
            UUID grantee = UUID.randomUUID();
            UUID owner = UUID.randomUUID();
            UUID stranger = UUID.randomUUID();
            UUID ownerWithoutAccess = UUID.randomUUID();
            UUID secondGrantee = UUID.randomUUID();
            List<UUID> userIds = List.of(grantee, stranger, ownerWithoutAccess, owner, secondGrantee, grantee);
            KalkanPage root = aRoot("root");
            KalkanPage child = KalkanMocks.child(root, "child");
            when(kalkanPageQueryService.getEntities(orgId, List.of(child.getId()))).thenReturn(List.of(child));
            // A third owner of the organization is not among the users.
            when(organizationMemberQueryService.findActiveUserIdsByRoles(orgId, Set.of(OrganizationMemberRole.OWNER)))
                    .thenReturn(Set.of(owner, ownerWithoutAccess, UUID.randomUUID()));
            // One owner may not open Kalkan.
            when(appAccessQueryService.findUserIdsWithAppAccess(orgId, App.KALKAN, userIds))
                    .thenReturn(Set.of(grantee, owner, stranger, secondGrantee));
            // The grant sits on the root.
            when(kalkanPermissionQueryService.findActiveGrantees(orgId, root.getId(), userIds))
                    .thenReturn(Set.of(grantee, secondGrantee));

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, child.getId(), userIds);

            // Assert: the grantees and the owner with access come back in the given order.
            assertThat(readers).containsExactly(grantee, owner, secondGrantee);
        }

        @Test
        @DisplayName("A page the organization does not have has no readers and no reader is looked up")
        void missingPage_looksUpNoReader() {
            // Arrange: the page is deleted, unknown or of another organization.
            UUID pageId = UUID.randomUUID();
            when(kalkanPageQueryService.getEntities(orgId, List.of(pageId))).thenReturn(List.of());

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, pageId, List.of(UUID.randomUUID()));

            // Assert: no reader, and neither members, access nor grants are read.
            assertThat(readers).isEmpty();
            verifyNoInteractions(organizationMemberQueryService, appAccessQueryService, kalkanPermissionQueryService);
        }

        @ParameterizedTest(name = "page given: {0}, users given: {1}")
        @CsvSource({"false, 1", "true, 0"})
        @DisplayName("A missing page id or an empty user list reads nothing")
        void noPageIdOrNoUsers_readsNothing(boolean pageGiven, int userCount) {
            // Arrange: either the page id or the users are missing.
            UUID pageId = null;
            if (pageGiven) {
                pageId = UUID.randomUUID();
            }
            List<UUID> userIds = Collections.nCopies(userCount, UUID.randomUUID());

            // Act: the readers of the mention are filtered.
            Set<UUID> readers = provider.filterReaders(orgId, pageId, userIds);

            // Assert: no reader and nothing was read.
            assertThat(readers).isEmpty();
            verifyNoInteractions(kalkanPageQueryService, organizationMemberQueryService, appAccessQueryService,
                    kalkanPermissionQueryService);
        }
    }

    private KalkanPage aRoot(String slug) {
        return KalkanMocks.root(orgId, slug);
    }

    private MentionTargetSummary aTarget(KalkanPage page, String title) {
        return new MentionTargetSummary(MentionEntityType.KALKAN_PAGE, page.getId(), title, "/pages/" + page.getId());
    }

    // Makes the user someone who may open Kalkan in the organization.
    private void givenKalkanReader() {
        when(appAccessQueryService.hasAppAccess(orgId, user.getId(), App.KALKAN)).thenReturn(true);
    }

    // The user may open Kalkan, the search finds these root pages and the user may view each.
    private void givenReaderFindsReadablePages(String search, List<KalkanPage> pages) {
        givenKalkanReader();
        when(kalkanPageQueryService.searchByTitle(orgId, search, 50)).thenReturn(pages);
        givenViewOnRootsOf(pages);
    }

    // A missing user, a disabled account that has app access, or a user the unstubbed access check refuses.
    private User aRefusedUser(Refusal refusal) {
        if (refusal == Refusal.MISSING_USER) {
            return null;
        }
        if (refusal == Refusal.DISABLED_ACCOUNT) {
            user.setStatus(UserStatus.DISABLED);
            // Lenient: the account status refuses the user before app access is asked.
            Mockito.lenient().when(appAccessQueryService.hasAppAccess(orgId, user.getId(), App.KALKAN))
                    .thenReturn(true);
        }
        return user;
    }

    // Gives the user VIEW on each of the given root pages.
    private void givenViewOnRootsOf(List<KalkanPage> roots) {
        Map<UUID, KalkanLevel> levels = new HashMap<>();
        for (KalkanPage root : roots) {
            levels.put(root.getId(), KalkanLevel.VIEW);
        }
        when(kalkanAccessQueryService.resolveLevels(orgId, levels.keySet(), user)).thenReturn(levels);
    }

    // A refused call may still ask for the titles of no page, so only the page reads are ruled out.
    private void verifyNoPageWasRead() {
        verify(kalkanPageQueryService, never()).searchByTitle(any(), any(), anyInt());
        verify(kalkanPageQueryService, never()).getEntities(any(), any());
    }
}
