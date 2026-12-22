package com.korur.oba.apps.kalkan.page.service.impl.unit;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kalkan.core.exception.enums.ExceptionDomainKalkanError;
import com.korur.oba.apps.kalkan.mock_data.KalkanMocks;
import com.korur.oba.apps.kalkan.page.dto.projection.KalkanPageStateProjection;
import com.korur.oba.apps.kalkan.page.dto.request.KalkanPageCreateRequest;
import com.korur.oba.apps.kalkan.page.dto.request.KalkanPageMoveRequest;
import com.korur.oba.apps.kalkan.page.dto.request.KalkanPageTranslationRequest;
import com.korur.oba.apps.kalkan.page.dto.request.KalkanPageUpdateRequest;
import com.korur.oba.apps.kalkan.page.dto.request.KalkanPageUpsertRequest;
import com.korur.oba.apps.kalkan.page.constant.KalkanPageConstant;
import com.korur.oba.apps.kalkan.page.entity.KalkanPage;
import com.korur.oba.apps.kalkan.page.entity.KalkanPageTranslation;
import com.korur.oba.apps.kalkan.page.enums.KalkanLocale;
import com.korur.oba.apps.kalkan.page.enums.KalkanUpsertOutcome;
import com.korur.oba.apps.kalkan.page.helper.KalkanPageHelper;
import com.korur.oba.apps.kalkan.page.mapper.KalkanPageMapper;
import com.korur.oba.apps.kalkan.page.mapper.KalkanPageMapperHelper;
import com.korur.oba.apps.kalkan.page.repository.KalkanPageRepository;
import com.korur.oba.apps.kalkan.page.repository.KalkanPageRevisionRepository;
import com.korur.oba.apps.kalkan.page.repository.KalkanPageTranslationRepository;
import com.korur.oba.apps.kalkan.page.service.KalkanPageQueryService;
import com.korur.oba.apps.kalkan.page.service.impl.KalkanPageServiceImpl;
import com.korur.oba.apps.kalkan.page.validator.KalkanPageValidator;
import com.korur.oba.apps.kalkan.permission.enums.KalkanLevel;
import com.korur.oba.apps.kalkan.permission.service.KalkanAccessQueryService;
import com.korur.oba.apps.kalkan.permission.service.KalkanPermissionService;
import com.korur.oba.connect.azure.service.BlobUrlRewriter;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.mention.dto.internal.MentionSyncCommand;
import com.korur.oba.shrine.mention.enums.MentionEntityType;
import com.korur.oba.shrine.mention.service.MentionService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KalkanPageServiceImplUnitTest {

    @Mock
    private KalkanPageRepository kalkanPageRepository;
    @Mock
    private KalkanPageTranslationRepository kalkanPageTranslationRepository;
    @Mock
    private KalkanPageRevisionRepository kalkanPageRevisionRepository;
    @Mock
    private KalkanPageQueryService kalkanPageQueryService;
    @Mock
    private KalkanAccessQueryService kalkanAccessQueryService;
    @Mock
    private KalkanPermissionService kalkanPermissionService;
    @Mock
    private MentionService mentionService;
    @Mock
    private KalkanPageMapper kalkanPageMapper;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private BlobUrlRewriter blobUrlRewriter;
    @Mock
    private LoggingService loggingService;

    private static final Instant NOW = Instant.parse("2026-11-06T09:00:00Z");

    private KalkanPageServiceImpl service;

    private final UUID organizationId = UUID.randomUUID();
    private final User user = KalkanMocks.user();

    @BeforeEach
    void setUp() {
        KalkanPageMapperHelper mapperHelper = new KalkanPageMapperHelper(userQueryService);
        service = new KalkanPageServiceImpl(kalkanPageRepository, kalkanPageTranslationRepository,
                kalkanPageRevisionRepository, kalkanPageQueryService, kalkanAccessQueryService,
                kalkanPermissionService, mentionService, kalkanPageMapper, mapperHelper,
                new KalkanPageHelper(loggingService),
                new KalkanPageValidator(kalkanPageRepository, mapperHelper, loggingService),
                blobUrlRewriter, loggingService, Clock.fixed(NOW, ZoneOffset.UTC));
        lenient().when(kalkanPageRepository.saveAndFlush(any(KalkanPage.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        lenient().when(blobUrlRewriter.stripMarkdownBlobUrlSignatures(any()))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private static KalkanPageTranslationRequest text(KalkanLocale locale, String title, String body) {
        return new KalkanPageTranslationRequest(locale, title, body);
    }

    private KalkanPageTranslation stored(KalkanPage page, KalkanLocale locale, String title, String body) {
        KalkanPageTranslation translation = new KalkanPageTranslation();
        translation.setPage(page);
        translation.setLocale(locale);
        translation.setTitle(title);
        translation.setBody(body);
        return translation;
    }

    /** A chain of pages below the root, one per slug; the last one is the deepest. */
    private List<KalkanPage> chain(KalkanPage root, int length) {
        List<KalkanPage> pages = new ArrayList<>();
        KalkanPage parent = root;
        for (int i = 0; i < length; i++) {
            parent = KalkanMocks.child(parent, "p" + i);
            pages.add(parent);
        }
        return pages;
    }

    @Nested
    class UpsertOutcome {

        private final KalkanPage page = KalkanMocks.root(organizationId, "docs");

        private void pageExists(Long pushedVersion, long version, String title, String body) {
            page.setVersion(version);
            page.setPushedVersion(pushedVersion);
            page.setUpdatedById(user.getId());
            page.setUpdatedAt(Instant.parse("2026-11-05T10:00:00Z"));
            when(kalkanPageRepository.findByOrganizationIdAndParentIsNullAndSlug(organizationId, "docs"))
                    .thenReturn(Optional.of(page));
            when(kalkanPageTranslationRepository.findByPage_IdOrderByLocaleAsc(page.getId()))
                    .thenReturn(List.of(stored(page, KalkanLocale.EN, title, body)));
        }

        private KalkanPageUpsertRequest push(String title, boolean force) {
            return new KalkanPageUpsertRequest("docs", null, null, List.of(text(KalkanLocale.EN, title, "body")), force);
        }

        private KalkanUpsertOutcome outcomeOf() {
            ArgumentCaptor<KalkanUpsertOutcome> captor = ArgumentCaptor.forClass(KalkanUpsertOutcome.class);
            verify(kalkanPageMapper).toUpsertResponse(any(), eq("docs"), captor.capture(), anyLong());
            return captor.getValue();
        }

        @Test
        void upsertByPath_missingRoot_createsAfterRootCheck() {
            when(kalkanPageRepository.findByOrganizationIdAndParentIsNullAndSlug(organizationId, "docs"))
                    .thenReturn(Optional.empty());
            when(kalkanPageMapper.toTranslationEntity(any())).thenReturn(new KalkanPageTranslation());

            service.upsertByPath(user, organizationId, push("T", false), false);

            verify(kalkanAccessQueryService).requireRootCreate(organizationId, user);
            verify(kalkanPermissionService).grantCreator(any(KalkanPage.class), eq(user.getId()));
            verify(kalkanPageRepository).markPushed(any());
            assertEquals(KalkanUpsertOutcome.CREATED, outcomeOf());
        }

        @Test
        void upsertByPath_bodyWithSignedBlobUrls_storesTheUnsignedBody() {
            when(kalkanPageRepository.findByOrganizationIdAndParentIsNullAndSlug(organizationId, "docs"))
                    .thenReturn(Optional.empty());
            when(blobUrlRewriter.stripMarkdownBlobUrlSignatures("![x](blob?sig=1)")).thenReturn("![x](blob)");
            when(kalkanPageMapper.toTranslationEntity(any())).thenReturn(new KalkanPageTranslation());
            KalkanPageUpsertRequest signed = new KalkanPageUpsertRequest("docs", null, null,
                    List.of(text(KalkanLocale.EN, "T", "![x](blob?sig=1)")), false);

            service.upsertByPath(user, organizationId, signed, false);

            ArgumentCaptor<KalkanPageTranslationRequest> stored =
                    ArgumentCaptor.forClass(KalkanPageTranslationRequest.class);
            verify(kalkanPageMapper).toTranslationEntity(stored.capture());
            assertEquals("![x](blob)", stored.getValue().body());
        }

        @Test
        void upsertByPath_sameContentButSignedBlobUrls_isUnchanged() {
            pageExists(3L, 3, "T", "![x](blob)");
            when(blobUrlRewriter.stripMarkdownBlobUrlSignatures("![x](blob?sig=1)")).thenReturn("![x](blob)");
            KalkanPageUpsertRequest signed = new KalkanPageUpsertRequest("docs", null, null,
                    List.of(text(KalkanLocale.EN, "T", "![x](blob?sig=1)")), false);

            service.upsertByPath(user, organizationId, signed, false);

            verify(kalkanPageRepository, never()).saveAndFlush(any());
            verify(kalkanPageRevisionRepository, never()).saveAll(any());
            assertEquals(KalkanUpsertOutcome.UNCHANGED, outcomeOf());
        }

        @Test
        void upsertByPath_missingRootDryRun_writesNothing() {
            when(kalkanPageRepository.findByOrganizationIdAndParentIsNullAndSlug(organizationId, "docs"))
                    .thenReturn(Optional.empty());

            service.upsertByPath(user, organizationId, push("T", false), true);

            verify(kalkanPageRepository, never()).saveAndFlush(any());
            verify(kalkanPermissionService, never()).grantCreator(any(), any());
            assertEquals(KalkanUpsertOutcome.CREATED, outcomeOf());
        }

        @Test
        void upsertByPath_sameContentWithNullPushedVersion_isUnchangedNotAConflict() {
            pageExists(null, 3, "T", "body");

            service.upsertByPath(user, organizationId, push("T", false), false);

            verify(kalkanPageRepository, never()).saveAndFlush(any());
            verify(kalkanPageRepository, never()).markPushed(any());
            assertEquals(KalkanUpsertOutcome.UNCHANGED, outcomeOf());
        }

        @Test
        void upsertByPath_changedContentPushedVersionNull_throwsChangedSincePush() {
            pageExists(null, 1, "Old", "body");

            ConflictException thrown = assertThrows(ConflictException.class,
                    () -> service.upsertByPath(user, organizationId, push("New", false), false));

            assertEquals("KLK_STA_004", thrown.getErrorCode());
            assertEquals("docs", thrown.getErrorValues().get("path"));
            verify(kalkanPageRepository, never()).saveAndFlush(any());
        }

        @Test
        void upsertByPath_pushedVersionOlderThanVersion_throwsChangedSincePush() {
            pageExists(2L, 3, "Old", "body");

            ConflictException thrown = assertThrows(ConflictException.class,
                    () -> service.upsertByPath(user, organizationId, push("New", false), false));

            assertEquals("KLK_STA_004", thrown.getErrorCode());
            assertEquals(user.getId().toString(), thrown.getErrorValues().get("updatedById"));
        }

        @Test
        void upsertByPath_pushedVersionEqualsVersion_updatesAndMarksPushed() {
            pageExists(3L, 3, "Old", "body");

            service.upsertByPath(user, organizationId, push("New", false), false);

            verify(kalkanPageRepository).saveAndFlush(page);
            verify(kalkanPageRepository).markPushed(page.getId());
            assertEquals(KalkanUpsertOutcome.UPDATED, outcomeOf());
        }

        @Test
        void upsertByPath_changedSincePushWithForce_updates() {
            pageExists(1L, 3, "Old", "body");

            service.upsertByPath(user, organizationId, push("New", true), false);

            verify(kalkanPageRepository).markPushed(page.getId());
            assertEquals(KalkanUpsertOutcome.UPDATED, outcomeOf());
        }

        @Test
        void upsertByPath_changedContentDryRun_answersUpdatedAndWritesNothing() {
            pageExists(3L, 3, "Old", "body");

            service.upsertByPath(user, organizationId, push("New", false), true);

            verify(kalkanPageRepository, never()).saveAndFlush(any());
            verify(kalkanPageRepository, never()).markPushed(any());
            assertEquals(KalkanUpsertOutcome.UPDATED, outcomeOf());
        }

        @Test
        void upsertByPath_changedContentDryRunWithoutForce_stillReportsTheConflict() {
            pageExists(1L, 3, "Old", "body");

            assertThrows(ConflictException.class,
                    () -> service.upsertByPath(user, organizationId, push("New", false), true));
        }

        @Test
        void upsertByPath_missingIntermediatePage_throwsParentPathMissing() {
            KalkanPageUpsertRequest request = new KalkanPageUpsertRequest("docs/a/b", null, null,
                    List.of(text(KalkanLocale.EN, "T", "b")), false);
            when(kalkanPageRepository.findByOrganizationIdAndParentIsNullAndSlug(organizationId, "docs"))
                    .thenReturn(Optional.of(page));
            when(kalkanPageRepository.findByParent_IdAndSlug(page.getId(), "a")).thenReturn(Optional.empty());

            ValidationException thrown = assertThrows(ValidationException.class,
                    () -> service.upsertByPath(user, organizationId, request, false));

            assertEquals("KLK_VAL_001", thrown.getErrorCode());
        }

        @Test
        void upsertByPath_reservedRootSlug_isRefused() {
            KalkanPageUpsertRequest request = new KalkanPageUpsertRequest("api", null, null,
                    List.of(text(KalkanLocale.EN, "T", "b")), false);
            when(kalkanPageRepository.findByOrganizationIdAndParentIsNullAndSlug(organizationId, "api"))
                    .thenReturn(Optional.empty());

            ValidationException thrown = assertThrows(ValidationException.class,
                    () -> service.upsertByPath(user, organizationId, request, false));

            assertEquals("KLK_VAL_007", thrown.getErrorCode());
        }

        @Test
        void upsertByPath_duplicateLocale_isRefused() {
            KalkanPageUpsertRequest request = new KalkanPageUpsertRequest("docs", null, null,
                    List.of(text(KalkanLocale.EN, "A", "a"), text(KalkanLocale.EN, "B", "b")), false);

            ValidationException thrown = assertThrows(ValidationException.class,
                    () -> service.upsertByPath(user, organizationId, request, false));

            assertEquals("KLK_VAL_005", thrown.getErrorCode());
        }
    }

    @Nested
    class MovePage {

        private final KalkanPage root = KalkanMocks.root(organizationId, "isms");

        private ValidationException refusedMove(KalkanPage page, UUID parentId) {
            return assertThrows(ValidationException.class, () -> service.movePage(user, organizationId, page.getId(),
                    new KalkanPageMoveRequest(parentId, 0, page.getVersion())));
        }

        private void found(KalkanPage... pages) {
            for (KalkanPage page : pages) {
                when(kalkanPageQueryService.getEntity(organizationId, page.getId())).thenReturn(page);
            }
            when(kalkanAccessQueryService.verifyLevel(eq(organizationId), any(KalkanPage.class), eq(user),
                    eq(KalkanLevel.EDIT))).thenReturn(KalkanLevel.EDIT);
        }

        @Test
        void movePage_intoOwnChild_throwsOwnSubtree() {
            KalkanPage a = KalkanMocks.child(root, "a");
            KalkanPage b = KalkanMocks.child(a, "b");
            found(a, b);

            ValidationException thrown = refusedMove(a, b.getId());

            assertEquals("KLK_VAL_004", thrown.getErrorCode());
            assertEquals("OWN_SUBTREE", thrown.getErrorValues().get("reason"));
        }

        @Test
        void movePage_intoItself_throwsOwnSubtree() {
            KalkanPage a = KalkanMocks.child(root, "a");
            found(a);

            assertEquals("OWN_SUBTREE", refusedMove(a, a.getId()).getErrorValues().get("reason"));
        }

        @Test
        void movePage_childToTopLevel_throwsPageToTop() {
            KalkanPage a = KalkanMocks.child(root, "a");
            found(a);

            assertEquals("PAGE_TO_TOP", refusedMove(a, null).getErrorValues().get("reason"));
        }

        @Test
        void movePage_resultingDepthAboveTen_throwsTooDeepWithMaxDepth() {
            KalkanPage moved = KalkanMocks.child(KalkanMocks.root(organizationId, "other"), "moved");
            List<KalkanPage> deep = chain(root, 8);
            KalkanPage target = deep.get(7);
            found(moved, target);
            when(kalkanPageRepository.findSubtreeHeight(moved.getId())).thenReturn(2);

            ValidationException thrown = refusedMove(moved, target.getId());

            assertEquals("TOO_DEEP", thrown.getErrorValues().get("reason"));
            assertEquals(10, thrown.getErrorValues().get("maxDepth"));
        }

        @Test
        void movePage_resultingDepthExactlyTen_isAllowed() {
            KalkanPage moved = KalkanMocks.child(KalkanMocks.root(organizationId, "other"), "moved");
            List<KalkanPage> deep = chain(root, 8);
            KalkanPage target = deep.get(7);
            found(moved, target);
            when(kalkanPageRepository.findSubtreeHeight(moved.getId())).thenReturn(1);

            service.movePage(user, organizationId, moved.getId(), new KalkanPageMoveRequest(target.getId(), 0, 0L));

            verify(kalkanPageRepository).saveAndFlush(moved);
            verify(kalkanPageRepository).updateDescendantRoot(moved.getId(), root.getId());
        }

        @Test
        void movePage_slugTakenAtTarget_throwsSlugTaken() {
            KalkanPage moved = KalkanMocks.child(root, "moved");
            KalkanPage target = KalkanMocks.child(root, "target");
            found(moved, target);
            when(kalkanPageRepository.findSubtreeHeight(moved.getId())).thenReturn(1);
            when(kalkanPageRepository.existsChildSlug(target.getId(), "moved", moved.getId())).thenReturn(true);

            ConflictException thrown = assertThrows(ConflictException.class, () -> service.movePage(user,
                    organizationId, moved.getId(), new KalkanPageMoveRequest(target.getId(), 0, 0L)));

            assertEquals("KLK_STA_001", thrown.getErrorCode());
            verify(kalkanPageRepository, never()).saveAndFlush(any());
        }

        @Test
        void movePage_withinSameRoot_doesNotRewriteDescendantRoots() {
            KalkanPage moved = KalkanMocks.child(root, "moved");
            KalkanPage target = KalkanMocks.child(root, "target");
            found(moved, target);
            when(kalkanPageRepository.findSubtreeHeight(moved.getId())).thenReturn(1);

            service.movePage(user, organizationId, moved.getId(), new KalkanPageMoveRequest(target.getId(), 3, 0L));

            verify(kalkanPageRepository, never()).updateDescendantRoot(any(), any());
            assertEquals(3, moved.getPosition());
        }

        @Test
        void movePage_staleVersion_throwsVersionOutdatedBeforeAnyWrite() {
            KalkanPage a = KalkanMocks.child(root, "a");
            a.setVersion(4);
            found(a);

            ConflictException thrown = assertThrows(ConflictException.class, () -> service.movePage(user,
                    organizationId, a.getId(), new KalkanPageMoveRequest(root.getId(), 0, 3L)));

            assertEquals("KLK_STA_002", thrown.getErrorCode());
            verify(kalkanPageRepository, never()).saveAndFlush(any());
        }

        @Test
        @DisplayName("Moving a page under another page leaves its stored mentions alone")
        void movedPage_leavesTheMentionsAlone() {
            // Arrange: the page and its new parent are in the same space.
            KalkanPage page = KalkanMocks.child(root, "a");
            KalkanPage target = KalkanMocks.child(root, "target");
            found(page, target);

            // Act: the user moves the page.
            service.movePage(user, organizationId, page.getId(), new KalkanPageMoveRequest(target.getId(), 0, 0L));

            // Assert: the page is written, but its mentions are not touched.
            verify(kalkanPageRepository).saveAndFlush(page);
            verifyNoInteractions(mentionService);
        }
    }

    @Nested
    @DisplayName("Moving a space root under a page of another space")
    class MoveRootUnderPage {

        private final KalkanPage isms = KalkanMocks.root(organizationId, "isms");
        private final KalkanPage target = KalkanMocks.child(isms, "target");
        private final KalkanPage moved = KalkanMocks.root(organizationId, "laws");

        private void bothFound() {
            when(kalkanPageQueryService.getEntity(organizationId, moved.getId())).thenReturn(moved);
            lenient().when(kalkanPageQueryService.getEntity(organizationId, target.getId())).thenReturn(target);
        }

        private void allowManage() {
            when(kalkanAccessQueryService.verifyLevel(eq(organizationId), any(KalkanPage.class), eq(user),
                    eq(KalkanLevel.MANAGE))).thenReturn(KalkanLevel.MANAGE);
        }

        private void moveUnder(UUID parentId, long version) {
            service.movePage(user, organizationId, moved.getId(), new KalkanPageMoveRequest(parentId, 2, version));
        }

        private void assertNothingChanged() {
            verify(kalkanPageRepository, never()).saveAndFlush(any());
            verify(kalkanPermissionService, never()).mergeIntoRoot(any(), any(), any());
        }

        @Test
        @DisplayName("A root moved under a page joins the target tree and its grants merge into the target root")
        void rootUnderPage_setsParentAndRootAndMergesGrantsIntoTargetRoot() {
            // Arrange: the caller manages both spaces and the moved root has a subtree one level deep.
            bothFound();
            allowManage();
            when(kalkanPageRepository.findSubtreeHeight(moved.getId())).thenReturn(1);

            // Act: the root is moved under the target page at position 2.
            moveUnder(target.getId(), 0L);

            // Assert: the root hangs under the target, belongs to the target space and its grants moved over.
            assertEquals(target, moved.getParent());
            assertEquals(isms.getId(), moved.getRootId());
            assertEquals(2, moved.getPosition());
            verify(kalkanPageRepository).updateDescendantRoot(moved.getId(), isms.getId());
            verify(kalkanPermissionService).mergeIntoRoot(user, moved, isms);
        }

        @Test
        @DisplayName("Only an administrator may turn a space into a page, so a lower role is refused before any write")
        void callerBelowAdmin_isRefusedBeforeAnyWrite() {
            // Arrange: the caller manages the root but is not an administrator.
            bothFound();
            when(kalkanAccessQueryService.verifyLevel(organizationId, moved, user, KalkanLevel.MANAGE))
                    .thenReturn(KalkanLevel.MANAGE);
            doThrow(new ForbiddenException(ExceptionDomainKalkanError.SEC_LEVEL_TOO_LOW, Map.of("role", "ADMIN")))
                    .when(kalkanAccessQueryService).requireRootCreate(organizationId, user);

            // Act and Assert: the move is refused and nothing is saved or merged.
            assertThrows(ForbiddenException.class, () -> moveUnder(target.getId(), 0L));
            assertNothingChanged();
        }

        @Test
        @DisplayName("A root the caller cannot see answers not found before the role is revealed")
        void movedRootHidden_isRefusedBeforeTheAdminCheck() {
            // Arrange: the caller has no grant on the moved root.
            bothFound();
            when(kalkanAccessQueryService.verifyLevel(organizationId, moved, user, KalkanLevel.MANAGE))
                    .thenThrow(new NotFoundException(ExceptionDomainKalkanError.NOT_PAGE_FOUND, Map.of()));

            // Act and Assert: the move answers not found and the administrator check never runs.
            assertThrows(NotFoundException.class, () -> moveUnder(target.getId(), 0L));
            verify(kalkanAccessQueryService, never()).requireRootCreate(any(), any());
            assertNothingChanged();
        }

        @Test
        @DisplayName("The caller must manage the receiving tree, so a lower level there is refused before any write")
        void targetRootBelowManage_isRefusedBeforeAnyWrite() {
            // Arrange: the caller manages the moved root but holds less than MANAGE on the target tree.
            bothFound();
            when(kalkanAccessQueryService.verifyLevel(organizationId, moved, user, KalkanLevel.MANAGE))
                    .thenReturn(KalkanLevel.MANAGE);
            when(kalkanAccessQueryService.verifyLevel(organizationId, target, user, KalkanLevel.MANAGE))
                    .thenThrow(new ForbiddenException(ExceptionDomainKalkanError.SEC_LEVEL_TOO_LOW, Map.of()));

            // Act and Assert: the move is refused and nothing is saved or merged.
            assertThrows(ForbiddenException.class, () -> moveUnder(target.getId(), 0L));
            assertNothingChanged();
        }

        @Test
        @DisplayName("A root cannot move under one of its own pages, which would cut the tree loose")
        void targetInsideMovedSubtree_isRefusedAsOwnSubtree() {
            // Arrange: the target page is a descendant of the moved root.
            KalkanPage inner = KalkanMocks.child(moved, "inner");
            when(kalkanPageQueryService.getEntity(organizationId, inner.getId())).thenReturn(inner);
            bothFound();
            allowManage();

            // Act: the root is moved under its own descendant.
            ValidationException thrown = assertThrows(ValidationException.class, () -> moveUnder(inner.getId(), 0L));

            // Assert: the refusal names the own-subtree reason and nothing is saved or merged.
            assertEquals("OWN_SUBTREE", thrown.getErrorValues().get("reason"));
            assertNothingChanged();
        }

        @Test
        @DisplayName("A root cannot move where its deepest page would pass the depth limit")
        void resultTooDeep_isRefusedAsTooDeep() {
            // Arrange: the moved subtree is as tall as the whole depth limit.
            bothFound();
            allowManage();
            when(kalkanPageRepository.findSubtreeHeight(moved.getId())).thenReturn(KalkanPageConstant.MAX_DEPTH);

            // Act: the root is moved under a page that is already two levels deep.
            ValidationException thrown = assertThrows(ValidationException.class, () -> moveUnder(target.getId(), 0L));

            // Assert: the refusal names the depth reason and nothing is saved or merged.
            assertEquals("TOO_DEEP", thrown.getErrorValues().get("reason"));
            assertNothingChanged();
        }

        @Test
        @DisplayName("A move based on an old version of the root is refused so a newer edit is not overwritten")
        void staleVersion_isRefusedAsVersionOutdated() {
            // Arrange: the stored root has a newer version than the one the caller saw.
            bothFound();
            allowManage();

            // Act: the move carries a version that is not the stored one.
            ConflictException thrown = assertThrows(ConflictException.class,
                    () -> moveUnder(target.getId(), moved.getVersion() + 1));

            // Assert: the refusal reports the outdated version and nothing is saved or merged.
            assertEquals("KLK_STA_002", thrown.getErrorCode());
            assertNothingChanged();
        }

        @Test
        @DisplayName("A root cannot move under a page that already has a child with its slug")
        void slugTakenUnderTarget_isRefusedAsSlugTaken() {
            // Arrange: a sibling under the target page already uses the slug of the moved root.
            bothFound();
            allowManage();
            when(kalkanPageRepository.existsChildSlug(target.getId(), moved.getSlug(), moved.getId()))
                    .thenReturn(true);

            // Act: the root is moved under the target page.
            ConflictException thrown = assertThrows(ConflictException.class, () -> moveUnder(target.getId(), 0L));

            // Assert: the refusal reports the taken slug and nothing is saved or merged.
            assertEquals("KLK_STA_001", thrown.getErrorCode());
            assertNothingChanged();
        }

        @Test
        @DisplayName("Moving a space under a page of another space leaves its stored mentions alone")
        void movedSpace_leavesTheMentionsAlone() {
            // Arrange: the caller manages both the space that moves and the space that receives it.
            bothFound();
            allowManage();

            // Act: the user moves the space.
            moveUnder(target.getId(), 0L);

            // Assert: the former space is written, but its mentions are not touched.
            verify(kalkanPageRepository).saveAndFlush(moved);
            verifyNoInteractions(mentionService);
        }
    }

    @Nested
    class SlugUniqueness {

        private final KalkanPage root = KalkanMocks.root(organizationId, "isms");

        @Test
        void createPage_rootSlugTaken_throwsSlugTaken() {
            when(kalkanPageRepository.existsRootSlug(organizationId, "isms", null)).thenReturn(true);

            ConflictException thrown = assertThrows(ConflictException.class, () -> service.createPage(user,
                    organizationId, new com.korur.oba.apps.kalkan.page.dto.request.KalkanPageCreateRequest(null, "isms",
                            null, false, List.of(text(KalkanLocale.EN, "T", "b")))));

            assertEquals("KLK_STA_001", thrown.getErrorCode());
            verify(kalkanPageRepository, never()).saveAndFlush(any());
        }

        @Test
        void createPage_rootSlugHeldByDeletedRoot_throwsSlugTakenNamingTheDeletedRoot() {
            UUID deletedRootId = UUID.randomUUID();
            when(kalkanPageRepository.findDeletedRootIdBySlug(organizationId, "isms"))
                    .thenReturn(Optional.of(deletedRootId));

            ConflictException thrown = assertThrows(ConflictException.class, () -> service.createPage(user,
                    organizationId, new com.korur.oba.apps.kalkan.page.dto.request.KalkanPageCreateRequest(null, "isms",
                            null, false, List.of(text(KalkanLocale.EN, "T", "b")))));

            assertEquals("KLK_STA_001", thrown.getErrorCode());
            assertEquals(deletedRootId.toString(), thrown.getErrorValues().get("deletedPageId"));
            verify(kalkanPageRepository, never()).saveAndFlush(any());
        }

        @Test
        void createPage_childSlugHeldByDeletedRoot_isNotLookedUp() {
            when(kalkanPageQueryService.getEntity(organizationId, root.getId())).thenReturn(root);
            when(kalkanAccessQueryService.verifyLevel(organizationId, root, user, KalkanLevel.EDIT))
                    .thenReturn(KalkanLevel.EDIT);
            when(kalkanPageRepository.existsChildSlug(root.getId(), "a", null)).thenReturn(true);

            assertThrows(ConflictException.class, () -> service.createPage(user, organizationId,
                    new com.korur.oba.apps.kalkan.page.dto.request.KalkanPageCreateRequest(root.getId(), "a", null,
                            false, List.of(text(KalkanLocale.EN, "T", "b")))));

            verify(kalkanPageRepository, never()).findDeletedRootIdBySlug(any(), any());
        }

        @Test
        void upsertByPath_rootSlugHeldByDeletedRootDryRun_throwsSlugTaken() {
            when(kalkanPageRepository.findByOrganizationIdAndParentIsNullAndSlug(organizationId, "isms"))
                    .thenReturn(Optional.empty());
            when(kalkanPageRepository.findDeletedRootIdBySlug(organizationId, "isms"))
                    .thenReturn(Optional.of(UUID.randomUUID()));
            KalkanPageUpsertRequest request = new KalkanPageUpsertRequest("isms", null, null,
                    List.of(text(KalkanLocale.EN, "T", "b")), false);

            ConflictException thrown = assertThrows(ConflictException.class,
                    () -> service.upsertByPath(user, organizationId, request, true));

            assertEquals("KLK_STA_001", thrown.getErrorCode());
            verify(kalkanPageMapper, never()).toUpsertResponse(any(), any(), any(), anyLong());
        }

        @Test
        void createPage_childSlugTaken_throwsSlugTaken() {
            when(kalkanPageQueryService.getEntity(organizationId, root.getId())).thenReturn(root);
            when(kalkanAccessQueryService.verifyLevel(organizationId, root, user, KalkanLevel.EDIT))
                    .thenReturn(KalkanLevel.EDIT);
            when(kalkanPageRepository.existsChildSlug(root.getId(), "a", null)).thenReturn(true);

            assertThrows(ConflictException.class, () -> service.createPage(user, organizationId,
                    new com.korur.oba.apps.kalkan.page.dto.request.KalkanPageCreateRequest(root.getId(), "a", null,
                            false, List.of(text(KalkanLocale.EN, "T", "b")))));
        }

        @Test
        void createPage_childBeyondMaxDepth_throwsTooDeep() {
            KalkanPage deepest = chain(root, 9).get(8);
            when(kalkanPageQueryService.getEntity(organizationId, deepest.getId())).thenReturn(deepest);
            when(kalkanAccessQueryService.verifyLevel(organizationId, deepest, user, KalkanLevel.EDIT))
                    .thenReturn(KalkanLevel.EDIT);

            ValidationException thrown = assertThrows(ValidationException.class, () -> service.createPage(user,
                    organizationId, new com.korur.oba.apps.kalkan.page.dto.request.KalkanPageCreateRequest(
                            deepest.getId(), "x", null, false, List.of(text(KalkanLocale.EN, "T", "b")))));

            assertEquals("TOO_DEEP", thrown.getErrorValues().get("reason"));
        }

        @Test
        void createPage_rootBelowAdmin_isRefusedBeforeTheSlugIsLooked() {
            org.mockito.Mockito.doThrow(new com.korur.oba.dojo.exception.internal.auth.ForbiddenException())
                    .when(kalkanAccessQueryService).requireRootCreate(organizationId, user);

            assertThrows(com.korur.oba.dojo.exception.internal.auth.ForbiddenException.class,
                    () -> service.createPage(user, organizationId,
                            new com.korur.oba.apps.kalkan.page.dto.request.KalkanPageCreateRequest(null, "isms", null,
                                    false, List.of(text(KalkanLocale.EN, "T", "b")))));
            verify(kalkanPageRepository, never()).existsRootSlug(any(), any(), any());
        }

        @Test
        void updatePage_renameToLiveSiblingSlug_throwsSlugTakenExcludingItself() {
            KalkanPage page = KalkanMocks.child(root, "a");
            when(kalkanPageQueryService.getEntity(organizationId, page.getId())).thenReturn(page);
            when(kalkanAccessQueryService.verifyLevel(organizationId, page, user, KalkanLevel.EDIT))
                    .thenReturn(KalkanLevel.EDIT);
            when(kalkanPageRepository.existsChildSlug(root.getId(), "b", page.getId())).thenReturn(true);

            assertThrows(ConflictException.class, () -> service.updatePage(user, organizationId, page.getId(),
                    new KalkanPageUpdateRequest("b", null, 0L, null)));
            verify(kalkanPageRepository, never()).saveAndFlush(any());
        }

        private void rootIsEditable() {
            when(kalkanPageQueryService.getEntity(organizationId, root.getId())).thenReturn(root);
            when(kalkanAccessQueryService.verifyLevel(organizationId, root, user, KalkanLevel.EDIT))
                    .thenReturn(KalkanLevel.MANAGE);
        }

        @Test
        void updatePage_rootSlugChanged_isRefusedAsFixed() {
            rootIsEditable();

            ValidationException thrown = assertThrows(ValidationException.class, () -> service.updatePage(user,
                    organizationId, root.getId(), new KalkanPageUpdateRequest("handbook", null, 0L, null)));

            assertEquals("KLK_VAL_009", thrown.getErrorCode());
            assertEquals(root.getId().toString(), thrown.getErrorValues().get("pageId"));
            assertEquals("isms", thrown.getErrorValues().get("slug"));
            assertEquals("isms", root.getSlug());
            verify(kalkanPageRepository, never()).existsRootSlug(any(), any(), any());
            verify(kalkanPageRepository, never()).saveAndFlush(any());
        }

        @Test
        void updatePage_rootSlugChangedToReservedSlug_isRefusedAsFixedBeforeAnyLookup() {
            rootIsEditable();

            ValidationException reserved = assertThrows(ValidationException.class, () -> service.updatePage(user,
                    organizationId, root.getId(), new KalkanPageUpdateRequest("onboarding", null, 0L, null)));

            assertEquals("KLK_VAL_009", reserved.getErrorCode());
            verify(kalkanPageRepository, never()).findDeletedRootIdBySlug(any(), any());
        }

        @Test
        void updatePage_rootSameSlug_writesTheOtherFields() {
            rootIsEditable();

            service.updatePage(user, organizationId, root.getId(), new KalkanPageUpdateRequest("isms", true, 0L, null));

            assertEquals("isms", root.getSlug());
            assertTrue(root.isCompliance());
            verify(kalkanPageRepository).saveAndFlush(root);
            verify(kalkanPageRepository, never()).existsRootSlug(any(), any(), any());
        }

        @Test
        void updatePage_rootWithoutSlug_writesTheOtherFields() {
            rootIsEditable();

            service.updatePage(user, organizationId, root.getId(), new KalkanPageUpdateRequest(null, true, 0L, null));

            assertEquals("isms", root.getSlug());
            verify(kalkanPageRepository).saveAndFlush(root);
        }

        @Test
        void updatePage_childSlugChanged_isWritten() {
            KalkanPage page = KalkanMocks.child(root, "a");
            when(kalkanPageQueryService.getEntity(organizationId, page.getId())).thenReturn(page);
            when(kalkanAccessQueryService.verifyLevel(organizationId, page, user, KalkanLevel.EDIT))
                    .thenReturn(KalkanLevel.EDIT);
            when(kalkanPageRepository.existsChildSlug(root.getId(), "b", page.getId())).thenReturn(false);

            service.updatePage(user, organizationId, page.getId(), new KalkanPageUpdateRequest("b", null, 0L, null));

            assertEquals("b", page.getSlug());
            verify(kalkanPageRepository).saveAndFlush(page);
        }

        @Test
        void updatePage_sameSlug_doesNotCheckUniqueness() {
            KalkanPage page = KalkanMocks.child(root, "a");
            when(kalkanPageQueryService.getEntity(organizationId, page.getId())).thenReturn(page);
            when(kalkanAccessQueryService.verifyLevel(organizationId, page, user, KalkanLevel.EDIT))
                    .thenReturn(KalkanLevel.EDIT);

            service.updatePage(user, organizationId, page.getId(), new KalkanPageUpdateRequest("a", null, 0L, null));

            verify(kalkanPageRepository, never()).existsChildSlug(any(), any(), any());
            verify(kalkanPageRepository, never()).saveAndFlush(any());
        }
    }

    @Nested
    @DisplayName("Deleting a page together with the pages below it")
    class DeletePage {

        @Test
        @DisplayName("Deleting a page keeps its stored mentions, so a restore finds them again")
        void deletedPage_leavesTheMentionsAlone() {
            // Arrange: the page is live.
            KalkanPage page = KalkanMocks.child(KalkanMocks.root(organizationId, "docs"), "a");
            when(kalkanPageQueryService.getEntity(organizationId, page.getId())).thenReturn(page);

            // Act: the user deletes the page.
            service.deletePage(user, organizationId, page.getId());

            // Assert: the page is deleted, but its mentions are not touched.
            verify(kalkanPageRepository).softDeleteSubtree(eq(page.getId()), eq(user.getId()), any());
            verifyNoInteractions(mentionService);
        }
    }

    @Nested
    class RestorePage {

        private KalkanPageStateProjection state(UUID id, UUID parentId, UUID rootId, String slug, boolean deleted,
                                                boolean parentDeleted) {
            KalkanPageStateProjection state = mock(KalkanPageStateProjection.class);
            lenient().when(state.getId()).thenReturn(id);
            lenient().when(state.getParentId()).thenReturn(parentId);
            lenient().when(state.getRootId()).thenReturn(rootId);
            lenient().when(state.getSlug()).thenReturn(slug);
            lenient().when(state.getDeleted()).thenReturn(deleted);
            lenient().when(state.getParentDeleted()).thenReturn(parentDeleted);
            return state;
        }

        @Test
        void restorePage_rootNeedsManage_childNeedsEdit() {
            UUID rootId = UUID.randomUUID();
            UUID childId = UUID.randomUUID();
            KalkanPageStateProjection rootState = state(rootId, null, null, "isms", false, false);
            KalkanPageStateProjection childState = state(childId, rootId, rootId, "a", false, false);
            when(kalkanPageRepository.findStateIncludingDeleted(rootId, organizationId)).thenReturn(Optional.of(rootState));
            when(kalkanPageRepository.findStateIncludingDeleted(childId, organizationId)).thenReturn(Optional.of(childState));
            when(kalkanAccessQueryService.verifyLevel(organizationId, rootId, rootId, user, KalkanLevel.MANAGE))
                    .thenReturn(KalkanLevel.MANAGE);
            when(kalkanAccessQueryService.verifyLevel(organizationId, childId, rootId, user, KalkanLevel.EDIT))
                    .thenReturn(KalkanLevel.EDIT);

            assertThrows(ValidationException.class, () -> service.restorePage(user, organizationId, rootId));
            assertThrows(ValidationException.class, () -> service.restorePage(user, organizationId, childId));

            verify(kalkanAccessQueryService).verifyLevel(organizationId, rootId, rootId, user, KalkanLevel.MANAGE);
            verify(kalkanAccessQueryService).verifyLevel(organizationId, childId, rootId, user, KalkanLevel.EDIT);
        }

        @Test
        void restorePage_livePage_throwsNotDeletedAfterTheLevelCheck() {
            UUID rootId = UUID.randomUUID();
            KalkanPageStateProjection liveState = state(rootId, null, null, "isms", false, false);
            when(kalkanPageRepository.findStateIncludingDeleted(rootId, organizationId))
                    .thenReturn(Optional.of(liveState));

            ValidationException thrown = assertThrows(ValidationException.class,
                    () -> service.restorePage(user, organizationId, rootId));

            assertEquals("KLK_VAL_008", thrown.getErrorCode());
            verify(kalkanAccessQueryService).verifyLevel(organizationId, rootId, rootId, user, KalkanLevel.MANAGE);
        }

        @Test
        void restorePage_parentDeleted_throwsParentDeleted() {
            UUID rootId = UUID.randomUUID();
            UUID childId = UUID.randomUUID();
            KalkanPageStateProjection deletedState = state(childId, rootId, rootId, "a", true, true);
            when(kalkanPageRepository.findStateIncludingDeleted(childId, organizationId))
                    .thenReturn(Optional.of(deletedState));

            ConflictException thrown = assertThrows(ConflictException.class,
                    () -> service.restorePage(user, organizationId, childId));

            assertEquals("KLK_STA_003", thrown.getErrorCode());
            verify(kalkanPageRepository, never()).restoreSubtree(any(), any(), any());
        }

        @Test
        void restorePage_rootSlugTaken_throwsSlugTaken() {
            UUID rootId = UUID.randomUUID();
            KalkanPageStateProjection deletedState = state(rootId, null, null, "isms", true, false);
            when(kalkanPageRepository.findStateIncludingDeleted(rootId, organizationId))
                    .thenReturn(Optional.of(deletedState));
            when(kalkanPageRepository.existsRootSlug(organizationId, "isms", null)).thenReturn(true);

            assertEquals("KLK_STA_001", assertThrows(ConflictException.class,
                    () -> service.restorePage(user, organizationId, rootId)).getErrorCode());
        }

        @Test
        void restorePage_childSlugTaken_throwsSlugTaken() {
            UUID rootId = UUID.randomUUID();
            UUID childId = UUID.randomUUID();
            KalkanPageStateProjection deletedState = state(childId, rootId, rootId, "a", true, false);
            when(kalkanPageRepository.findStateIncludingDeleted(childId, organizationId))
                    .thenReturn(Optional.of(deletedState));
            when(kalkanPageRepository.existsChildSlug(rootId, "a", null)).thenReturn(true);

            assertThrows(ConflictException.class, () -> service.restorePage(user, organizationId, childId));
            verify(kalkanPageRepository, never()).restoreSubtree(any(), any(), any());
        }

        @Test
        void restorePage_subtreeWouldExceedMaxDepth_throwsTooDeepBeforeAnyWrite() {
            UUID rootId = UUID.randomUUID();
            UUID childId = UUID.randomUUID();
            KalkanPageStateProjection deletedState = state(childId, rootId, rootId, "b", true, false);
            when(kalkanPageRepository.findStateIncludingDeleted(childId, organizationId))
                    .thenReturn(Optional.of(deletedState));
            when(kalkanPageRepository.findRestoredDepth(childId)).thenReturn(11);

            ValidationException thrown = assertThrows(ValidationException.class,
                    () -> service.restorePage(user, organizationId, childId));

            assertEquals("KLK_VAL_004", thrown.getErrorCode());
            assertEquals("TOO_DEEP", thrown.getErrorValues().get("reason"));
            assertEquals(10, thrown.getErrorValues().get("maxDepth"));
            verify(kalkanPageRepository, never()).restoreSubtree(any(), any(), any());
            verify(kalkanPageTranslationRepository, never()).restoreBySubtree(any(), any(), any());
        }

        @Test
        void restorePage_subtreeExactlyAtMaxDepth_isRestored() {
            UUID rootId = UUID.randomUUID();
            UUID childId = UUID.randomUUID();
            KalkanPageStateProjection deletedState = state(childId, rootId, rootId, "b", true, false);
            when(kalkanPageRepository.findStateIncludingDeleted(childId, organizationId))
                    .thenReturn(Optional.of(deletedState));
            when(kalkanPageRepository.findRestoredDepth(childId)).thenReturn(10);

            service.restorePage(user, organizationId, childId);

            verify(kalkanPageRepository).restoreSubtree(eq(childId), eq(user.getId()), any());
        }

        @Test
        void restorePage_unknownPage_throwsNotFound() {
            UUID pageId = UUID.randomUUID();
            when(kalkanPageRepository.findStateIncludingDeleted(pageId, organizationId)).thenReturn(Optional.empty());

            assertEquals("KLK_NOT_001", assertThrows(
                    com.korur.oba.dojo.exception.internal.business.NotFoundException.class,
                    () -> service.restorePage(user, organizationId, pageId)).getErrorCode());
            verify(kalkanAccessQueryService, never()).verifyLevel(any(), any(UUID.class), any(), any(), any());
        }

        @Test
        @DisplayName("Restoring a page brings it back with the mentions it still has")
        void restoredPage_leavesTheMentionsAlone() {
            // Arrange: the space is deleted; without a parent it is a root.
            UUID rootId = UUID.randomUUID();
            KalkanPageStateProjection deletedSpace = state(rootId, null, null, "docs", true, false);
            when(kalkanPageRepository.findStateIncludingDeleted(rootId, organizationId))
                    .thenReturn(Optional.of(deletedSpace));

            // Act: the user restores the space.
            service.restorePage(user, organizationId, rootId);

            // Assert: the space is restored, but its mentions are not touched.
            verify(kalkanPageRepository).restoreSubtree(eq(rootId), eq(user.getId()), any());
            verifyNoInteractions(mentionService);
        }
    }

    // The database gives the inserted page this id, and reads its one English translation back with this body.
    private void aNewPageIsStoredAs(UUID pageId, String body) {
        when(kalkanPageRepository.saveAndFlush(any(KalkanPage.class))).thenAnswer(invocation -> {
            KalkanPage inserted = invocation.getArgument(0);
            inserted.setId(pageId);
            return inserted;
        });
        KalkanPageTranslation translation = new KalkanPageTranslation();
        translation.setLocale(KalkanLocale.EN);
        translation.setBody(body);
        when(kalkanPageMapper.toTranslationEntity(any())).thenReturn(translation);
        when(kalkanPageTranslationRepository.findByPage_IdOrderByLocaleAsc(pageId)).thenReturn(List.of(translation));
    }

    // The mapper is a mock, so it writes the new body onto the stored translation here, as the real one does.
    private void theMapperWritesTheNewBodyOnto(KalkanPageTranslation translation) {
        doAnswer(invocation -> {
            KalkanPageTranslationRequest request = invocation.getArgument(1);
            translation.setBody(request.body());
            return null;
        }).when(kalkanPageMapper).updateTranslationEntity(eq(translation), any());
    }

    @Nested
    @DisplayName("Storing the mentions of a page that is created")
    class CreatePageMentions {

        @Test
        @DisplayName("A new page stores the mentions of its text for its creator, with nobody named beside the text")
        void newPage_storesTheMentionsOfItsTextForItsCreator() {
            // Arrange: a new root page is stored with one English text.
            UUID pageId = UUID.randomUUID();
            aNewPageIsStoredAs(pageId, "Welcome");

            // Act: the user creates the page.
            service.createPage(user, organizationId, new KalkanPageCreateRequest(null, "docs", 0, false,
                    List.of(text(KalkanLocale.EN, "T", "Welcome"))));

            // Assert: the mentions belong to the page, its organization and its creator, and no user is added by hand.
            verify(mentionService).syncMentions(new MentionSyncCommand(organizationId, MentionEntityType.KALKAN_PAGE,
                    pageId, user.getId(), "Welcome", List.of(), Set.of()));
        }

        @Test
        @DisplayName("The mentions of a new page are read and stored only after the page and its text are flushed")
        void newPage_storesTheMentionsAfterTheFlush() {
            // Arrange: a new root page is stored with one English text.
            UUID pageId = UUID.randomUUID();
            aNewPageIsStoredAs(pageId, "Welcome");

            // Act: the user creates the page.
            service.createPage(user, organizationId, new KalkanPageCreateRequest(null, "docs", 0, false,
                    List.of(text(KalkanLocale.EN, "T", "Welcome"))));

            // Assert: page and text are flushed first, then the text is read back and its mentions are stored.
            InOrder order = inOrder(kalkanPageRepository, kalkanPageTranslationRepository, mentionService);
            order.verify(kalkanPageRepository).saveAndFlush(any(KalkanPage.class));
            order.verify(kalkanPageTranslationRepository).saveAllAndFlush(any());
            order.verify(kalkanPageTranslationRepository).findByPage_IdOrderByLocaleAsc(pageId);
            order.verify(mentionService).syncMentions(any());
        }

        @Test
        @DisplayName("A new page whose mentions cannot be stored fails as a whole, so the save is rolled back")
        void failedMentions_failTheSave() {
            // Arrange
            // A new root page is stored with one English text.
            aNewPageIsStoredAs(UUID.randomUUID(), "Welcome");
            // Storing the mentions fails.
            IllegalStateException failure = new IllegalStateException("mentions not stored");
            doThrow(failure).when(mentionService).syncMentions(any());
            KalkanPageCreateRequest request = new KalkanPageCreateRequest(null, "docs", 0, false,
                    List.of(text(KalkanLocale.EN, "T", "Welcome")));

            // Act: the user creates the page.
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> service.createPage(user, organizationId, request));

            // Assert: the failure reaches the caller unchanged.
            assertSame(failure, thrown);
        }
    }

    @Nested
    @DisplayName("Storing the mentions of a page that is updated")
    class UpdatePageMentions {

        private final KalkanPage page = KalkanMocks.child(KalkanMocks.root(organizationId, "docs"), "a");
        private final KalkanPageTranslation english = stored(page, KalkanLocale.EN, "T", "Welcome");
        private final KalkanPageTranslation turkish = stored(page, KalkanLocale.TR, "B", "Merhaba");

        @BeforeEach
        void theUserMayEditThePage() {
            when(kalkanPageQueryService.getEntity(organizationId, page.getId())).thenReturn(page);
            when(kalkanAccessQueryService.verifyLevel(organizationId, page, user, KalkanLevel.EDIT))
                    .thenReturn(KalkanLevel.EDIT);
        }

        private MentionSyncCommand storedMentions() {
            ArgumentCaptor<MentionSyncCommand> captor = ArgumentCaptor.forClass(MentionSyncCommand.class);
            verify(mentionService).syncMentions(captor.capture());
            return captor.getValue();
        }

        // The changes that leave the text of the page alone.
        private static List<Arguments> changesWithoutText() {
            return List.of(
                    Arguments.of(Named.of("slug", new KalkanPageUpdateRequest("b", null, 0L, null))),
                    Arguments.of(Named.of("compliance mark", new KalkanPageUpdateRequest(null, true, 0L, null))));
        }

        @Test
        @DisplayName("Saving only the English text keeps the mentions of the stored Turkish text")
        void onlyEnglishChanged_readsTheMentionsOfTheTurkishTextToo() {
            // Arrange
            // The page is stored in both languages.
            when(kalkanPageTranslationRepository.findByPage_IdOrderByLocaleAsc(page.getId()))
                    .thenReturn(List.of(turkish, english));
            // The save writes the new English body.
            theMapperWritesTheNewBodyOnto(english);

            // Act: the user saves a new English text.
            service.updatePage(user, organizationId, page.getId(), new KalkanPageUpdateRequest(null, null, 0L,
                    List.of(text(KalkanLocale.EN, "T", "Goodbye"))));

            // Assert: the mentions are read from the new English and the stored Turkish text, for the same page and user.
            MentionSyncCommand mentions = storedMentions();
            assertTrue(mentions.text().contains("Goodbye"));
            assertTrue(mentions.text().contains("Merhaba"));
            assertEquals(page.getId(), mentions.sourceId());
            assertEquals(user.getId(), mentions.actorId());
        }

        @Test
        @DisplayName("Adding a language stores the mentions of the new text as well")
        void languageAdded_readsTheMentionsOfTheNewText() {
            // Arrange
            // The page has only an English text before the save, and both languages after it.
            when(kalkanPageTranslationRepository.findByPage_IdOrderByLocaleAsc(page.getId()))
                    .thenReturn(List.of(english))
                    .thenReturn(List.of(turkish, english));
            // The Turkish text of the request becomes a new translation.
            when(kalkanPageMapper.toTranslationEntity(any())).thenReturn(turkish);

            // Act: the user adds the Turkish text.
            service.updatePage(user, organizationId, page.getId(), new KalkanPageUpdateRequest(null, null, 0L,
                    List.of(text(KalkanLocale.TR, "B", "Merhaba"))));

            // Assert: the mentions are read from the added and the stored text.
            MentionSyncCommand mentions = storedMentions();
            assertTrue(mentions.text().contains("Merhaba"));
            assertTrue(mentions.text().contains("Welcome"));
        }

        @Test
        @DisplayName("The mentions of new text are read and stored only after the page is flushed")
        void changedText_storesTheMentionsAfterTheFlush() {
            // Arrange
            // The page is stored with an English text.
            when(kalkanPageTranslationRepository.findByPage_IdOrderByLocaleAsc(page.getId()))
                    .thenReturn(List.of(english));
            // The save writes the new English body.
            theMapperWritesTheNewBodyOnto(english);

            // Act: the user saves a new English text.
            service.updatePage(user, organizationId, page.getId(), new KalkanPageUpdateRequest(null, null, 0L,
                    List.of(text(KalkanLocale.EN, "T", "Goodbye"))));

            // Assert: the page is flushed first, then the text is read back and its mentions are stored.
            InOrder order = inOrder(kalkanPageRepository, kalkanPageTranslationRepository, mentionService);
            order.verify(kalkanPageRepository).saveAndFlush(page);
            order.verify(kalkanPageTranslationRepository).findByPage_IdOrderByLocaleAsc(page.getId());
            order.verify(mentionService).syncMentions(any());
        }

        @Test
        @DisplayName("A save whose mentions cannot be stored fails as a whole, so it is rolled back")
        void failedMentions_failTheSave() {
            // Arrange
            // The page is stored with an English text.
            when(kalkanPageTranslationRepository.findByPage_IdOrderByLocaleAsc(page.getId()))
                    .thenReturn(List.of(english));
            // The save writes the new English body.
            theMapperWritesTheNewBodyOnto(english);
            // Storing the mentions fails.
            IllegalStateException failure = new IllegalStateException("mentions not stored");
            doThrow(failure).when(mentionService).syncMentions(any());
            KalkanPageUpdateRequest request = new KalkanPageUpdateRequest(null, null, 0L,
                    List.of(text(KalkanLocale.EN, "T", "Goodbye")));

            // Act: the user saves a new English text.
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> service.updatePage(user, organizationId, page.getId(), request));

            // Assert: the failure reaches the caller unchanged.
            assertSame(failure, thrown);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("changesWithoutText")
        @DisplayName("A save of only the slug or the compliance mark leaves the stored mentions alone")
        void onlySlugOrComplianceChanged_leavesTheMentionsAlone(KalkanPageUpdateRequest request) {
            // Act: the user saves the change without any text.
            service.updatePage(user, organizationId, page.getId(), request);

            // Assert: the page is written, but its mentions are not touched.
            verify(kalkanPageRepository).saveAndFlush(page);
            verifyNoInteractions(mentionService);
        }

        @Test
        @DisplayName("A save of only a new title leaves the stored mentions alone")
        void onlyTitleChanged_leavesTheMentionsAlone() {
            // Arrange: the page is stored with an English text.
            when(kalkanPageTranslationRepository.findByPage_IdOrderByLocaleAsc(page.getId()))
                    .thenReturn(List.of(english));

            // Act: the user saves a new title with the body the page already has.
            service.updatePage(user, organizationId, page.getId(), new KalkanPageUpdateRequest(null, null, 0L,
                    List.of(text(KalkanLocale.EN, "New title", "Welcome"))));

            // Assert: the page is written, but its mentions are not touched.
            verify(kalkanPageRepository).saveAndFlush(page);
            verifyNoInteractions(mentionService);
        }

        @Test
        @DisplayName("A save with the text the page already has leaves the stored mentions alone")
        void identicalText_leavesTheMentionsAlone() {
            // Arrange: the page is stored with an English text.
            when(kalkanPageTranslationRepository.findByPage_IdOrderByLocaleAsc(page.getId()))
                    .thenReturn(List.of(english));

            // Act: the user saves the same title and body again.
            service.updatePage(user, organizationId, page.getId(), new KalkanPageUpdateRequest(null, null, 0L,
                    List.of(text(KalkanLocale.EN, "T", "Welcome"))));

            // Assert: the mentions are not touched.
            verifyNoInteractions(mentionService);
        }
    }

    @Nested
    @DisplayName("Storing the mentions of a page that is pushed")
    class UpsertByPathMentions {

        private final KalkanPage page = KalkanMocks.root(organizationId, "docs");
        private final KalkanPageTranslation english = stored(page, KalkanLocale.EN, "T", "Welcome");

        // The page is stored in version 3 with an English text; the last push wrote the given version.
        private void aStoredPageLastPushedInVersion(long pushedVersion) {
            page.setVersion(3);
            page.setPushedVersion(pushedVersion);
            page.setUpdatedAt(NOW);
            when(kalkanPageRepository.findByOrganizationIdAndParentIsNullAndSlug(organizationId, "docs"))
                    .thenReturn(Optional.of(page));
            when(kalkanPageTranslationRepository.findByPage_IdOrderByLocaleAsc(page.getId()))
                    .thenReturn(List.of(english));
        }

        private KalkanPageUpsertRequest aPushOf(String body) {
            return new KalkanPageUpsertRequest("docs", null, null, List.of(text(KalkanLocale.EN, "T", body)), false);
        }

        // The pushes that change the page but carry the text it already has.
        private static List<Arguments> pushesWithoutNewText() {
            List<KalkanPageTranslationRequest> storedText = List.of(text(KalkanLocale.EN, "T", "Welcome"));
            return List.of(
                    Arguments.of(Named.of("position", new KalkanPageUpsertRequest("docs", 5, null, storedText, false))),
                    Arguments.of(Named.of("compliance mark",
                            new KalkanPageUpsertRequest("docs", null, true, storedText, false))));
        }

        @Test
        @DisplayName("A push of a new page stores its mentions after the page is written and before it is marked as pushed")
        void newPage_storesTheMentionsBetweenTheWriteAndThePushMark() {
            // Arrange
            // No page has the pushed path yet.
            when(kalkanPageRepository.findByOrganizationIdAndParentIsNullAndSlug(organizationId, "docs"))
                    .thenReturn(Optional.empty());
            // The new page is stored with the pushed text.
            UUID pageId = UUID.randomUUID();
            aNewPageIsStoredAs(pageId, "Welcome");

            // Act: the page is pushed.
            service.upsertByPath(user, organizationId, aPushOf("Welcome"), false);

            // Assert: page and text are written first, then the mentions, and the push mark comes last.
            InOrder order = inOrder(kalkanPageRepository, kalkanPageTranslationRepository, mentionService);
            order.verify(kalkanPageRepository).saveAndFlush(any(KalkanPage.class));
            order.verify(kalkanPageTranslationRepository).saveAllAndFlush(any());
            order.verify(mentionService).syncMentions(new MentionSyncCommand(organizationId,
                    MentionEntityType.KALKAN_PAGE, pageId, user.getId(), "Welcome", List.of(), Set.of()));
            order.verify(kalkanPageRepository).markPushed(pageId);
        }

        @Test
        @DisplayName("A push of new text stores its mentions after the page is written and before it is marked as pushed")
        void changedText_storesTheMentionsBetweenTheWriteAndThePushMark() {
            // Arrange
            // Nobody changed the page since the last push.
            aStoredPageLastPushedInVersion(3);
            // The push writes the new English body.
            theMapperWritesTheNewBodyOnto(english);

            // Act: a new text is pushed.
            service.upsertByPath(user, organizationId, aPushOf("Goodbye"), false);

            // Assert: the page is written first, then the mentions of the new text, and the push mark comes last.
            InOrder order = inOrder(kalkanPageRepository, mentionService);
            order.verify(kalkanPageRepository).saveAndFlush(page);
            order.verify(mentionService).syncMentions(new MentionSyncCommand(organizationId,
                    MentionEntityType.KALKAN_PAGE, page.getId(), user.getId(), "Goodbye", List.of(), Set.of()));
            order.verify(kalkanPageRepository).markPushed(page.getId());
        }

        @Test
        @DisplayName("A push whose mentions cannot be stored fails and is not marked as pushed")
        void failedMentions_failThePushBeforeItIsMarked() {
            // Arrange
            // Nobody changed the page since the last push.
            aStoredPageLastPushedInVersion(3);
            // The push writes the new English body.
            theMapperWritesTheNewBodyOnto(english);
            // Storing the mentions fails.
            IllegalStateException failure = new IllegalStateException("mentions not stored");
            doThrow(failure).when(mentionService).syncMentions(any());

            // Act: a new text is pushed.
            IllegalStateException thrown = assertThrows(IllegalStateException.class,
                    () -> service.upsertByPath(user, organizationId, aPushOf("Goodbye"), false));

            // Assert: the failure reaches the caller, and the push mark is never set.
            assertSame(failure, thrown);
            verify(kalkanPageRepository, never()).markPushed(any());
        }

        @Test
        @DisplayName("A push of only a new title leaves the stored mentions alone")
        void onlyTitleChanged_leavesTheMentionsAlone() {
            // Arrange: nobody changed the page since the last push.
            aStoredPageLastPushedInVersion(3);

            // Act: a new title is pushed with the body the page already has.
            service.upsertByPath(user, organizationId, new KalkanPageUpsertRequest("docs", null, null,
                    List.of(text(KalkanLocale.EN, "New title", "Welcome")), false), false);

            // Assert: the page is written, but its mentions are not touched.
            verify(kalkanPageRepository).saveAndFlush(page);
            verifyNoInteractions(mentionService);
        }

        @Test
        @DisplayName("A push that changes nothing leaves the stored mentions alone")
        void unchangedPage_leavesTheMentionsAlone() {
            // Arrange: the page already has the pushed text.
            aStoredPageLastPushedInVersion(3);

            // Act: the same text is pushed again.
            service.upsertByPath(user, organizationId, aPushOf("Welcome"), false);

            // Assert: the mentions are not touched.
            verifyNoInteractions(mentionService);
        }

        @Test
        @DisplayName("A dry run for a new page stores no mentions")
        void dryRunOfANewPage_storesNoMentions() {
            // Arrange: no page has the pushed path yet.
            when(kalkanPageRepository.findByOrganizationIdAndParentIsNullAndSlug(organizationId, "docs"))
                    .thenReturn(Optional.empty());

            // Act: the push is only tried out.
            service.upsertByPath(user, organizationId, aPushOf("Welcome"), true);

            // Assert: no mention is stored.
            verifyNoInteractions(mentionService);
        }

        @Test
        @DisplayName("A dry run with new text for a stored page leaves its mentions alone")
        void dryRunOfChangedText_leavesTheMentionsAlone() {
            // Arrange: nobody changed the page since the last push.
            aStoredPageLastPushedInVersion(3);

            // Act: a push of new text is only tried out.
            service.upsertByPath(user, organizationId, aPushOf("Goodbye"), true);

            // Assert: the mentions are not touched.
            verifyNoInteractions(mentionService);
        }

        @Test
        @DisplayName("A push refused because the page was edited since the last push leaves the stored mentions alone")
        void pageEditedSinceTheLastPush_leavesTheMentionsAlone() {
            // Arrange: the page was edited after the last push.
            aStoredPageLastPushedInVersion(2);

            // Act: a new text is pushed without force.
            ConflictException thrown = assertThrows(ConflictException.class,
                    () -> service.upsertByPath(user, organizationId, aPushOf("Goodbye"), false));

            // Assert: the push is refused as changed since the last push, and the mentions are not touched.
            assertEquals("KLK_STA_004", thrown.getErrorCode());
            verifyNoInteractions(mentionService);
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("pushesWithoutNewText")
        @DisplayName("A push that changes only the position or the compliance mark leaves the stored mentions alone")
        void onlyPositionOrComplianceChanged_leavesTheMentionsAlone(KalkanPageUpsertRequest request) {
            // Arrange: nobody changed the page since the last push.
            aStoredPageLastPushedInVersion(3);

            // Act: the change is pushed with the text the page already has.
            service.upsertByPath(user, organizationId, request, false);

            // Assert: the page is written, but its mentions are not touched.
            verify(kalkanPageRepository).saveAndFlush(page);
            verifyNoInteractions(mentionService);
        }
    }
}
