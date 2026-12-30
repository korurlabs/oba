package com.korur.oba.apps.skills.lesson.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.identity.service.impl.SkillsUserQueryServiceImpl;
import com.korur.oba.apps.skills.lesson.dto.derived.LessonDelivery;
import com.korur.oba.apps.skills.lesson.dto.internal.LessonEvidenceViewInternal;
import com.korur.oba.apps.skills.lesson.dto.internal.LessonReaderViewInternal;
import com.korur.oba.apps.skills.lesson.dto.projection.LessonDeliveryProjection;
import com.korur.oba.apps.skills.lesson.dto.request.LessonDeliveryRequest;
import com.korur.oba.apps.skills.lesson.dto.request.LessonEvidenceRequest;
import com.korur.oba.apps.skills.lesson.dto.request.LessonRequest;
import com.korur.oba.apps.skills.lesson.dto.response.LessonDeliveryCreatedResponse;
import com.korur.oba.apps.skills.lesson.dto.response.LessonDeliveryResponse;
import com.korur.oba.apps.skills.lesson.dto.response.LessonDetailResponse;
import com.korur.oba.apps.skills.lesson.dto.response.LessonEvidenceCreatedResponse;
import com.korur.oba.apps.skills.lesson.dto.response.LessonFiltersResponse;
import com.korur.oba.apps.skills.lesson.dto.response.LessonListResponse;
import com.korur.oba.apps.skills.lesson.dto.response.embedded.LessonEvidenceResponse;
import com.korur.oba.apps.skills.lesson.dto.response.embedded.LessonReferenceResponse;
import com.korur.oba.apps.skills.lesson.dto.response.embedded.LessonSessionResponse;
import com.korur.oba.apps.skills.lesson.entity.Lesson;
import com.korur.oba.apps.skills.lesson.entity.LessonEvidence;
import com.korur.oba.apps.skills.lesson.enums.LessonEvidenceKind;
import com.korur.oba.apps.skills.lesson.enums.LessonEvidenceSource;
import com.korur.oba.apps.skills.lesson.enums.LessonStatus;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Every field a lesson response or a new lesson carries is copied from the lesson, the request, the
 * repositories and users the mapper looks up once per page or lesson, or what the caller decided for the
 * reader, so a field left out of the mapper fails here.
 */
@ExtendWith(MockitoExtension.class)
class LessonMapperUnitTest {

    private static final Instant CREATED_AT = Instant.parse("2026-12-01T08:00:00Z");
    private static final Instant UPDATED_AT = Instant.parse("2026-12-01T09:30:00Z");

    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private SkillsUserQueryService skillsUserQueryService;

    @InjectMocks
    private LessonMapper lessonMapper;

    @Nested
    @DisplayName("Showing a page of lessons in the lesson list")
    class ToListResponses {

        @Test
        @DisplayName("A person who left keeps their name and kind on the lessons they wrote")
        void authorWhoLeft_keepsNameAndKind() {
            // Arrange: a lesson whose author was deleted since, read through the user lookup itself, which finds
            // deleted users too.
            Lesson lesson = aLesson(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
            User authorWhoLeft = User.builder().id(lesson.getUserId()).kind(UserKind.HUMAN).email("ada@example.com")
                    .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build()).build();
            authorWhoLeft.setDeleted(true);
            UserQueryService userQueryService = mock(UserQueryService.class);
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(lesson.getOrganizationId(),
                    Set.of(lesson.getUserId())))
                    .thenReturn(List.of(authorWhoLeft));
            SkillsUserQueryService userLookup = new SkillsUserQueryServiceImpl(userQueryService,
                    mock(OrganizationMemberQueryService.class), mock(LoggingService.class));
            LessonMapper mapperOverTheUserLookup = new LessonMapper(repositoryQueryService, userLookup,
                    new DeliveryProposalProperties("https://skills.example.com"));
            LessonReaderViewInternal hidden = new LessonReaderViewInternal(null, null, false, false);

            // Act
            List<LessonListResponse> rows = mapperOverTheUserLookup.toListResponses(List.of(lesson),
                    Map.of(lesson.getId(), hidden), Map.of());

            // Assert: the author is still named and still marked as a person.
            assertEquals(new LessonReferenceResponse(lesson.getUserId(), "Ada Lovelace", UserKind.HUMAN),
                    rows.getFirst().user());
        }

        @Test
        @DisplayName("Every field comes from the lesson, the lookups or what the caller decided for the reader")
        void lessonWithEveryField_carriesEveryField() {
            // Arrange: a decided lesson, the lookups of the page and what the reader sees of the lesson.
            Lesson lesson = aDecidedLesson();
            Session session = Session.builder().sessionId("session-1").title("Fix the login").build();
            session.setId(UUID.randomUUID());
            Set<UUID> userIds = Set.of(lesson.getUserId(), lesson.getDecidedByUserId());
            when(repositoryQueryService.getEntitiesByIds(lesson.getOrganizationId(), Set.of(lesson.getRepositoryId())))
                    .thenReturn(List.of(aRepository(lesson.getRepositoryId(), "oba")));
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(lesson.getOrganizationId(), userIds))
                    .thenReturn(Map.of(lesson.getUserId(), "Ada", lesson.getDecidedByUserId(), "Bo"));
            when(skillsUserQueryService.getKinds(lesson.getOrganizationId(), userIds))
                    .thenReturn(Map.of(lesson.getUserId(), UserKind.HUMAN, lesson.getDecidedByUserId(),
                            UserKind.AGENT));
            LessonReaderViewInternal readerView = new LessonReaderViewInternal("session-1", session, true, false);

            // Act
            List<LessonListResponse> rows = lessonMapper.toListResponses(List.of(lesson),
                    Map.of(lesson.getId(), readerView), Map.of(lesson.getId(), 3L));

            // Assert: the lesson's own fields.
            assertEquals(1, rows.size());
            LessonListResponse row = rows.getFirst();
            assertEquals(lesson.getId(), row.id());
            assertEquals("Check the tenant", row.title());
            assertEquals("Every query filters by organization.", row.body());
            assertEquals(CREATED_AT, row.createdAt());
            assertEquals(UPDATED_AT, row.updatedAt());
            assertEquals(LessonStatus.APPROVED, row.status());
            assertEquals(Instant.parse("2026-12-01T09:00:00Z"), row.decidedAt());
            assertEquals("Seen twice", row.decisionReason());
            // Assert: the repository, author and reviewer the mapper looked up.
            assertEquals(lesson.getRepositoryId(), row.repository().id());
            assertEquals("oba", row.repository().name());
            assertNull(row.repository().userKind());
            assertEquals(lesson.getUserId(), row.user().id());
            assertEquals("Ada", row.user().name());
            assertEquals(UserKind.HUMAN, row.user().userKind());
            assertEquals(lesson.getDecidedByUserId(), row.decidedBy().id());
            assertEquals("Bo", row.decidedBy().name());
            assertEquals(UserKind.AGENT, row.decidedBy().userKind());
            // Assert: what the caller decided for the reader, and the recurrence count it read.
            assertEquals("session-1", row.claudeSessionId());
            assertEquals(session.getId(), row.session().id());
            assertEquals("session-1", row.session().sessionId());
            assertEquals("Fix the login", row.session().title());
            assertTrue(row.canEdit());
            assertFalse(row.canDecide());
            assertEquals(3L, row.recurrences());
        }

        @Test
        @DisplayName("A page of three lessons reads the repositories once, the names once and the kinds once")
        void threeLessons_readEachKindOnce() {
            // Arrange: three lessons of one organization; one of the whole organization, one undecided.
            UUID organizationId = UUID.randomUUID();
            UUID repositoryId = UUID.randomUUID();
            UUID authorId = UUID.randomUUID();
            Lesson first = aLesson(organizationId, repositoryId, authorId);
            Lesson second = aLesson(organizationId, repositoryId, authorId);
            Lesson third = aLesson(organizationId, null, authorId);
            when(repositoryQueryService.getEntitiesByIds(organizationId, Set.of(repositoryId)))
                    .thenReturn(List.of(aRepository(repositoryId, "oba")));
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, Set.of(authorId)))
                    .thenReturn(Map.of(authorId, "Ada"));
            when(skillsUserQueryService.getKinds(organizationId, Set.of(authorId)))
                    .thenReturn(Map.of(authorId, UserKind.HUMAN));
            LessonReaderViewInternal hidden = new LessonReaderViewInternal(null, null, false, false);

            // Act
            List<LessonListResponse> rows = lessonMapper.toListResponses(List.of(first, second, third),
                    Map.of(first.getId(), hidden, second.getId(), hidden, third.getId(), hidden),
                    Map.of(second.getId(), 2L));

            // Assert: one lookup per kind for the whole page.
            verify(repositoryQueryService, times(1)).getEntitiesByIds(any(), any());
            verify(skillsUserQueryService, times(1)).getDisplayNamesIncludingDeleted(any(), any());
            verify(skillsUserQueryService, times(1)).getKinds(eq(organizationId), any());
            // Assert: each value lands on its own row, in the page's order.
            assertEquals(List.of(first.getId(), second.getId(), third.getId()),
                    List.of(rows.get(0).id(), rows.get(1).id(), rows.get(2).id()));
            assertEquals("oba", rows.get(0).repository().name());
            assertNull(rows.get(2).repository());
            assertNull(rows.get(0).decidedBy());
            assertNull(rows.get(0).session());
            assertNull(rows.get(0).claudeSessionId());
            assertEquals(0L, rows.get(0).recurrences());
            assertEquals(2L, rows.get(1).recurrences());
        }
    }

    @Nested
    @DisplayName("Showing a lesson on its detail page")
    class ToDetailResponse {

        @Test
        @DisplayName("Every field comes from the lesson, the names the mapper read, the reader's view and the events")
        void decidedLessonWithAnEvent_carriesEveryField() {
            // Arrange: a decided lesson of "oba", its session as the reader sees it, and one recurrence an agent sent.
            Lesson lesson = aDecidedLesson();
            Session session = Session.builder().sessionId("session-1").title("Fix the login").build();
            session.setId(UUID.randomUUID());
            LessonReaderViewInternal readerView = new LessonReaderViewInternal("session-1", session, false, true);
            LessonEvidence evidence = anEvent();
            Set<UUID> userIds = Set.of(lesson.getUserId(), lesson.getDecidedByUserId(), evidence.getUserId());
            when(repositoryQueryService.getEntitiesByIds(lesson.getOrganizationId(), Set.of(lesson.getRepositoryId())))
                    .thenReturn(List.of(aRepository(lesson.getRepositoryId(), "oba")));
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(lesson.getOrganizationId(), userIds))
                    .thenReturn(Map.of(lesson.getUserId(), "Ada", lesson.getDecidedByUserId(), "Bo",
                            evidence.getUserId(), "Scout"));
            when(skillsUserQueryService.getKinds(lesson.getOrganizationId(), userIds)).thenReturn(Map.of(
                    lesson.getUserId(), UserKind.HUMAN, lesson.getDecidedByUserId(), UserKind.HUMAN,
                    evidence.getUserId(), UserKind.AGENT));

            // Act
            LessonDetailResponse detail = lessonMapper.toDetailResponse(lesson, readerView,
                    List.of(new LessonEvidenceViewInternal(evidence, "session-2")), 3L);

            // Assert: the lesson's own fields.
            assertEquals(lesson.getId(), detail.id());
            assertEquals("Check the tenant", detail.title());
            assertEquals("Every query filters by organization.", detail.body());
            assertEquals(CREATED_AT, detail.createdAt());
            assertEquals(UPDATED_AT, detail.updatedAt());
            assertEquals(LessonStatus.APPROVED, detail.status());
            assertEquals(Instant.parse("2026-12-01T09:00:00Z"), detail.decidedAt());
            assertEquals("Seen twice", detail.decisionReason());
            assertEquals(3L, detail.recurrences());
            // Assert: the repository, author and reviewer the mapper looked up.
            assertEquals(new LessonReferenceResponse(lesson.getRepositoryId(), "oba", null), detail.repository());
            assertEquals(new LessonReferenceResponse(lesson.getUserId(), "Ada", UserKind.HUMAN), detail.user());
            assertEquals(new LessonReferenceResponse(lesson.getDecidedByUserId(), "Bo", UserKind.HUMAN),
                    detail.decidedBy());
            // Assert: what the caller decided for the reader.
            assertEquals("session-1", detail.claudeSessionId());
            assertEquals(new LessonSessionResponse(session.getId(), "session-1", "Fix the login"), detail.session());
            assertFalse(detail.canEdit());
            assertTrue(detail.canDecide());
            // Assert: the event with its sender the mapper looked up and the session id the caller let through.
            assertEquals(1, detail.evidence().size());
            LessonEvidenceResponse event = detail.evidence().getFirst();
            assertEquals(evidence.getId(), event.id());
            assertEquals(LessonEvidenceKind.RECURRENCE, event.kind());
            assertEquals(LessonEvidenceSource.CI_FAILURE, event.source());
            assertEquals("https://github.com/korurlabs/oba/actions/runs/1", event.url());
            assertEquals("Tenant filter missing", event.excerpt());
            assertEquals(new LessonReferenceResponse(evidence.getUserId(), "Scout", UserKind.AGENT), event.user());
            assertEquals("session-2", event.claudeSessionId());
            assertEquals(CREATED_AT, event.createdAt());
        }

        @Test
        @DisplayName("An undecided lesson of the whole organization names no repository, reviewer or session")
        void undecidedOrganizationLesson_namesOnlyItsAuthor() {
            // Arrange: an undecided lesson of the whole organization whose session the reader may not read.
            UUID authorId = UUID.randomUUID();
            Lesson lesson = aLesson(UUID.randomUUID(), null, authorId);
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(lesson.getOrganizationId(), Set.of(authorId)))
                    .thenReturn(Map.of(authorId, "Ada"));
            when(skillsUserQueryService.getKinds(lesson.getOrganizationId(), Set.of(authorId)))
                    .thenReturn(Map.of(authorId, UserKind.HUMAN));

            // Act
            LessonDetailResponse detail = lessonMapper.toDetailResponse(lesson,
                    new LessonReaderViewInternal(null, null, false, false), List.of(), 0L);

            // Assert: only the author is named, and the reader may neither edit nor decide.
            assertNull(detail.repository());
            assertEquals(new LessonReferenceResponse(authorId, "Ada", UserKind.HUMAN), detail.user());
            assertNull(detail.decidedBy());
            assertNull(detail.claudeSessionId());
            assertNull(detail.session());
            assertFalse(detail.canEdit());
            assertFalse(detail.canDecide());
            assertEquals(LessonStatus.PROPOSED, detail.status());
            assertEquals(0L, detail.recurrences());
            assertTrue(detail.evidence().isEmpty());
        }
    }

    @Nested
    @DisplayName("Putting the lesson filter together")
    class ToFiltersResponse {

        @Test
        @DisplayName("The options name each repository and author, by name with unknown names last")
        void repositoriesAndAuthors_areNamedAndSorted() {
            // Arrange: "oba" and a repository no longer found, and the authors Bo and an agent named Ada.
            UUID organizationId = UUID.randomUUID();
            UUID obaId = UUID.randomUUID();
            UUID goneId = UUID.randomUUID();
            UUID boId = UUID.randomUUID();
            UUID adaId = UUID.randomUUID();
            when(repositoryQueryService.getEntitiesByIds(organizationId, List.of(goneId, obaId)))
                    .thenReturn(List.of(aRepository(obaId, "oba")));
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, List.of(boId, adaId)))
                    .thenReturn(Map.of(boId, "Bo", adaId, "Ada"));
            when(skillsUserQueryService.getKinds(organizationId, List.of(boId, adaId)))
                    .thenReturn(Map.of(boId, UserKind.HUMAN, adaId, UserKind.AGENT));

            // Act
            LessonFiltersResponse filters = lessonMapper.toFiltersResponse(organizationId, List.of(goneId, obaId),
                    List.of(boId, adaId));

            // Assert: the repositories without a kind, the authors with theirs, each list by name.
            assertEquals(List.of(new LessonReferenceResponse(obaId, "oba", null),
                    new LessonReferenceResponse(goneId, null, null)), filters.repositories());
            assertEquals(List.of(new LessonReferenceResponse(adaId, "Ada", UserKind.AGENT),
                    new LessonReferenceResponse(boId, "Bo", UserKind.HUMAN)), filters.users());
        }

        @Test
        @DisplayName("However many repositories and authors the lessons name, each kind is read once")
        void severalRepositoriesAndAuthors_areReadOnceEach() {
            // Arrange: two repositories and two authors.
            UUID organizationId = UUID.randomUUID();
            List<UUID> repositoryIds = List.of(UUID.randomUUID(), UUID.randomUUID());
            List<UUID> userIds = List.of(UUID.randomUUID(), UUID.randomUUID());

            // Act
            LessonFiltersResponse filters = lessonMapper.toFiltersResponse(organizationId, repositoryIds, userIds);

            // Assert: one lookup per kind, and an option per repository and author.
            verify(repositoryQueryService, times(1)).getEntitiesByIds(any(), any());
            verify(skillsUserQueryService, times(1)).getDisplayNamesIncludingDeleted(any(), any());
            verify(skillsUserQueryService, times(1)).getKinds(eq(organizationId), any());
            assertEquals(2, filters.repositories().size());
            assertEquals(2, filters.users().size());
        }

        @Test
        @DisplayName("An organization without lessons offers no options")
        void noLessons_offerNoOptions() {
            // Act
            LessonFiltersResponse filters = lessonMapper.toFiltersResponse(UUID.randomUUID(), List.of(), List.of());

            // Assert
            assertTrue(filters.repositories().isEmpty());
            assertTrue(filters.users().isEmpty());
        }
    }

    @Nested
    @DisplayName("Delivering the lesson titles of a page to a checkout")
    class ToDeliveryResponses {

        @Test
        @DisplayName("Each title row is delivered without its text, with its repository and whether it changed")
        void titleRows_areDeliveredWithRepositoryAndChange() {
            // Arrange: a lesson of "oba" changed after the checkout last read, and an older lesson of the whole
            // organization.
            UUID organizationId = UUID.randomUUID();
            UUID repositoryId = UUID.randomUUID();
            Instant seenAt = Instant.parse("2026-12-01T09:00:00Z");
            TitleRow changed = new TitleRow(UUID.randomUUID(), "Check the tenant", repositoryId, UPDATED_AT);
            TitleRow unchanged = new TitleRow(UUID.randomUUID(), "Name the branch", null, CREATED_AT);
            when(repositoryQueryService.getEntitiesByIds(organizationId, Set.of(repositoryId)))
                    .thenReturn(List.of(aRepository(repositoryId, "oba")));

            // Act
            List<LessonDeliveryResponse> delivered = lessonMapper.toDeliveryResponses(organizationId,
                    List.of(changed, unchanged), seenAt);

            // Assert: the changed lesson of "oba", without its text.
            assertEquals(2, delivered.size());
            assertEquals(changed.getId(), delivered.get(0).id());
            assertEquals("Check the tenant", delivered.get(0).title());
            assertNull(delivered.get(0).body());
            assertEquals("oba", delivered.get(0).repository());
            assertTrue(delivered.get(0).changed());
            assertEquals(UPDATED_AT, delivered.get(0).updatedAt());
            // Assert: the unchanged lesson of the whole organization, without a repository.
            assertEquals(unchanged.getId(), delivered.get(1).id());
            assertEquals("Name the branch", delivered.get(1).title());
            assertNull(delivered.get(1).body());
            assertNull(delivered.get(1).repository());
            assertFalse(delivered.get(1).changed());
            assertEquals(CREATED_AT, delivered.get(1).updatedAt());
        }

        @Test
        @DisplayName("Two lessons of the same repository read the repository once")
        void sameRepositoryTwice_isReadOnce() {
            // Arrange: two lessons of "oba".
            UUID organizationId = UUID.randomUUID();
            UUID repositoryId = UUID.randomUUID();
            when(repositoryQueryService.getEntitiesByIds(organizationId, Set.of(repositoryId)))
                    .thenReturn(List.of(aRepository(repositoryId, "oba")));

            // Act
            List<LessonDeliveryResponse> delivered = lessonMapper.toDeliveryResponses(organizationId,
                    List.of(new TitleRow(UUID.randomUUID(), "Check the tenant", repositoryId, UPDATED_AT),
                            new TitleRow(UUID.randomUUID(), "Name the branch", repositoryId, UPDATED_AT)),
                    null);

            // Assert: one lookup, and both lessons name the repository.
            verify(repositoryQueryService, times(1)).getEntitiesByIds(any(), any());
            assertEquals("oba", delivered.get(0).repository());
            assertEquals("oba", delivered.get(1).repository());
        }

        @Test
        @DisplayName("On a checkout's first read no lesson counts as changed")
        void firstRead_marksNothingChanged() {
            // Act: the checkout has never read the lessons.
            List<LessonDeliveryResponse> delivered = lessonMapper.toDeliveryResponses(UUID.randomUUID(),
                    List.of(new TitleRow(UUID.randomUUID(), "Check the tenant", null, UPDATED_AT)), null);

            // Assert
            assertFalse(delivered.getFirst().changed());
        }
    }

    @Nested
    @DisplayName("Delivering the lessons a checkout's search found")
    class ToSearchedDeliveryResponses {

        @Test
        @DisplayName("A lesson found is delivered with its text, its repository and whether it changed")
        void foundLesson_isDeliveredWithText() {
            // Arrange: a lesson of "oba" that changed after the checkout last read.
            Lesson lesson = aDecidedLesson();
            when(repositoryQueryService.getEntitiesByIds(lesson.getOrganizationId(), Set.of(lesson.getRepositoryId())))
                    .thenReturn(List.of(aRepository(lesson.getRepositoryId(), "oba")));

            // Act
            List<LessonDeliveryResponse> delivered = lessonMapper.toSearchedDeliveryResponses(List.of(lesson),
                    Instant.parse("2026-12-01T09:00:00Z"));

            // Assert
            assertEquals(1, delivered.size());
            assertEquals(lesson.getId(), delivered.getFirst().id());
            assertEquals("Check the tenant", delivered.getFirst().title());
            assertEquals("Every query filters by organization.", delivered.getFirst().body());
            assertEquals("oba", delivered.getFirst().repository());
            assertTrue(delivered.getFirst().changed());
            assertEquals(UPDATED_AT, delivered.getFirst().updatedAt());
        }

        @Test
        @DisplayName("Two lessons found in the same repository read the repository once, and an older one is unchanged")
        void sameRepositoryTwice_isReadOnce() {
            // Arrange: two lessons of "oba"; the checkout last read after both changed.
            UUID organizationId = UUID.randomUUID();
            UUID repositoryId = UUID.randomUUID();
            Lesson first = aLesson(organizationId, repositoryId, UUID.randomUUID());
            Lesson second = aLesson(organizationId, repositoryId, UUID.randomUUID());
            ReflectionTestUtils.setField(first, "updatedAt", CREATED_AT);
            ReflectionTestUtils.setField(second, "updatedAt", CREATED_AT);
            when(repositoryQueryService.getEntitiesByIds(organizationId, Set.of(repositoryId)))
                    .thenReturn(List.of(aRepository(repositoryId, "oba")));

            // Act
            List<LessonDeliveryResponse> delivered = lessonMapper.toSearchedDeliveryResponses(List.of(first, second),
                    UPDATED_AT);

            // Assert: one lookup; both name the repository, and neither changed since the last read.
            verify(repositoryQueryService, times(1)).getEntitiesByIds(any(), any());
            assertEquals("oba", delivered.get(1).repository());
            assertFalse(delivered.get(0).changed());
            assertFalse(delivered.get(1).changed());
        }
    }

    @Nested
    @DisplayName("Putting a page of delivered lessons together with its ETag")
    class ToDelivery {

        @Test
        @DisplayName("The page and the ETag are kept as given")
        void pageAndEtag_areKeptAsGiven() {
            // Arrange
            Page<LessonDeliveryResponse> lessons = new PageImpl<>(List.of());

            // Act
            LessonDelivery delivery = lessonMapper.toDelivery(lessons, "etag-1");

            // Assert
            assertSame(lessons, delivery.lessons());
            assertEquals("etag-1", delivery.etag());
        }
    }

    @Nested
    @DisplayName("Answering a lesson a machine added")
    class ToDeliveryCreatedResponse {

        @Test
        @DisplayName("The new lesson's id and its page under the configured web address are given")
        void newLesson_carriesIdAndPage() {
            // Arrange: Skills is configured with its web address, and a machine added a lesson.
            LessonMapper mapperWithWebAddress = new LessonMapper(repositoryQueryService, skillsUserQueryService,
                    new DeliveryProposalProperties("https://skills.example.com"));
            Lesson lesson = aLesson(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

            // Act
            LessonDeliveryCreatedResponse created = mapperWithWebAddress.toDeliveryCreatedResponse(lesson);

            // Assert
            assertEquals(lesson.getId(), created.id());
            assertEquals("https://skills.example.com/lessons/" + lesson.getId(), created.url());
        }

        @Test
        @DisplayName("A web address configured with a trailing slash gives the page one slash, not two")
        void webAddressWithTrailingSlash_givesOneSlash() {
            // Arrange: the web address was configured ending in a slash.
            LessonMapper mapperWithWebAddress = new LessonMapper(repositoryQueryService, skillsUserQueryService,
                    new DeliveryProposalProperties("https://skills.example.com/"));
            Lesson lesson = aLesson(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());

            // Act
            LessonDeliveryCreatedResponse created = mapperWithWebAddress.toDeliveryCreatedResponse(lesson);

            // Assert
            assertEquals("https://skills.example.com/lessons/" + lesson.getId(), created.url());
        }
    }

    @Nested
    @DisplayName("Answering a recorded recurrence")
    class ToEvidenceCreatedResponse {

        @Test
        @DisplayName("Only the new event's id is answered")
        void newEvent_carriesItsId() {
            // Arrange
            UUID evidenceId = UUID.randomUUID();

            // Act
            LessonEvidenceCreatedResponse created = lessonMapper.toEvidenceCreatedResponse(evidenceId);

            // Assert
            assertEquals(evidenceId, created.id());
        }
    }

    @Nested
    @DisplayName("Turning what a machine sent into a lesson request")
    class ToLessonRequest {

        @Test
        @DisplayName("The title and text come from the machine, the repository from the checkout")
        void machineLesson_carriesTitleTextAndRepository() {
            // Arrange
            UUID repositoryId = UUID.randomUUID();

            // Act
            LessonRequest request = lessonMapper.toLessonRequest(aMachineLesson(), repositoryId);

            // Assert
            assertEquals("Check the tenant", request.title());
            assertEquals("Every query filters by organization.", request.body());
            assertEquals(repositoryId, request.repositoryId());
        }
    }

    @Nested
    @DisplayName("Creating a lesson from a request")
    class ToEntity {

        @Test
        @DisplayName("The text and repository come from the request, the rest from the caller, without a decision")
        void request_becomesAnUndecidedLesson() {
            // Arrange
            LessonRequest request = new LessonRequest("Check the tenant", "Every query filters by organization.",
                    UUID.randomUUID());
            UUID organizationId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            // Act
            Lesson lesson = lessonMapper.toEntity(request, organizationId, userId, "session-1", LessonStatus.PROPOSED);

            // Assert
            assertNull(lesson.getId());
            assertEquals("Check the tenant", lesson.getTitle());
            assertEquals("Every query filters by organization.", lesson.getBody());
            assertEquals(request.repositoryId(), lesson.getRepositoryId());
            assertEquals(organizationId, lesson.getOrganizationId());
            assertEquals(userId, lesson.getUserId());
            assertEquals("session-1", lesson.getClaudeSessionId());
            assertEquals(LessonStatus.PROPOSED, lesson.getStatus());
            assertNull(lesson.getDecidedByUserId());
            assertNull(lesson.getDecidedAt());
            assertNull(lesson.getDecisionReason());
        }
    }

    @Nested
    @DisplayName("Changing a lesson")
    class UpdateEntity {

        @Test
        @DisplayName("The text and repository are replaced; the author, status and decision stay")
        void request_replacesTextAndRepositoryOnly() {
            // Arrange: a decided lesson moved to the whole organization.
            Lesson lesson = aDecidedLesson();
            UUID author = lesson.getUserId();
            LessonRequest request = new LessonRequest("Check the tenant twice", "Every query and job filters.", null);

            // Act
            lessonMapper.updateEntity(lesson, request);

            // Assert
            assertEquals("Check the tenant twice", lesson.getTitle());
            assertEquals("Every query and job filters.", lesson.getBody());
            assertNull(lesson.getRepositoryId());
            assertEquals(author, lesson.getUserId());
            assertEquals(LessonStatus.APPROVED, lesson.getStatus());
            assertEquals("Seen twice", lesson.getDecisionReason());
        }
    }

    @Nested
    @DisplayName("Recording the events that lead to or repeat a lesson")
    class ToEvidence {

        @Test
        @DisplayName("The event a machine sends with a new lesson is recorded field by field, as its proposal")
        void machineLesson_recordsItsEvent() {
            // Arrange
            UUID lessonId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            // Act
            LessonEvidence evidence = lessonMapper.toEvidence(aMachineLesson(), lessonId, userId);

            // Assert
            assertNull(evidence.getId());
            assertEquals(lessonId, evidence.getLessonId());
            assertEquals(userId, evidence.getUserId());
            assertEquals(LessonEvidenceKind.PROPOSAL, evidence.getKind());
            assertEquals(LessonEvidenceSource.PR_REVIEW, evidence.getSource());
            assertEquals("https://github.com/korurlabs/oba/pull/1", evidence.getUrl());
            assertEquals("Tenant filter missing", evidence.getExcerpt());
            assertEquals("session-1", evidence.getClaudeSessionId());
        }

        @Test
        @DisplayName("A later event that repeats an approved lesson is recorded field by field, as a recurrence")
        void recurrence_isRecorded() {
            // Arrange
            LessonEvidenceRequest request = new LessonEvidenceRequest(LessonEvidenceSource.CI_FAILURE,
                    "https://github.com/korurlabs/oba/actions/runs/1", "Tenant filter missing", "session-2");
            UUID lessonId = UUID.randomUUID();
            UUID userId = UUID.randomUUID();

            // Act
            LessonEvidence evidence = lessonMapper.toEvidence(request, lessonId, userId);

            // Assert
            assertNull(evidence.getId());
            assertEquals(lessonId, evidence.getLessonId());
            assertEquals(userId, evidence.getUserId());
            assertEquals(LessonEvidenceKind.RECURRENCE, evidence.getKind());
            assertEquals(LessonEvidenceSource.CI_FAILURE, evidence.getSource());
            assertEquals("https://github.com/korurlabs/oba/actions/runs/1", evidence.getUrl());
            assertEquals("Tenant filter missing", evidence.getExcerpt());
            assertEquals("session-2", evidence.getClaudeSessionId());
        }
    }

    private static Lesson aLesson(UUID organizationId, UUID repositoryId, UUID userId) {
        Lesson lesson = Lesson.builder()
                .title("Check the tenant")
                .body("Every query filters by organization.")
                .organizationId(organizationId)
                .repositoryId(repositoryId)
                .userId(userId)
                .status(LessonStatus.PROPOSED)
                .build();
        lesson.setId(UUID.randomUUID());
        return lesson;
    }

    /** A lesson title row, as the delivery query returns it. */
    private record TitleRow(UUID getId, String getTitle, UUID getRepositoryId, Instant getUpdatedAt)
            implements LessonDeliveryProjection {
    }

    private static Repository aRepository(UUID repositoryId, String name) {
        Repository repository = Repository.builder().name(name).build();
        repository.setId(repositoryId);
        return repository;
    }

    private static Lesson aDecidedLesson() {
        Lesson lesson = Lesson.builder()
                .title("Check the tenant")
                .body("Every query filters by organization.")
                .claudeSessionId("session-1")
                .organizationId(UUID.randomUUID())
                .repositoryId(UUID.randomUUID())
                .userId(UUID.randomUUID())
                .status(LessonStatus.APPROVED)
                .decidedByUserId(UUID.randomUUID())
                .decidedAt(Instant.parse("2026-12-01T09:00:00Z"))
                .decisionReason("Seen twice")
                .build();
        lesson.setId(UUID.randomUUID());
        ReflectionTestUtils.setField(lesson, "createdAt", CREATED_AT);
        ReflectionTestUtils.setField(lesson, "updatedAt", UPDATED_AT);
        return lesson;
    }

    private static LessonEvidence anEvent() {
        LessonEvidence evidence = LessonEvidence.builder()
                .lessonId(UUID.randomUUID())
                .userId(UUID.randomUUID())
                .kind(LessonEvidenceKind.RECURRENCE)
                .source(LessonEvidenceSource.CI_FAILURE)
                .url("https://github.com/korurlabs/oba/actions/runs/1")
                .excerpt("Tenant filter missing")
                .claudeSessionId("session-2")
                .build();
        evidence.setId(UUID.randomUUID());
        ReflectionTestUtils.setField(evidence, "createdAt", CREATED_AT);
        return evidence;
    }

    private static LessonDeliveryRequest aMachineLesson() {
        return new LessonDeliveryRequest("git@github.com:korurlabs/oba.git", "Check the tenant",
                "Every query filters by organization.", false, "session-1", LessonEvidenceSource.PR_REVIEW,
                "https://github.com/korurlabs/oba/pull/1", "Tenant filter missing");
    }
}
