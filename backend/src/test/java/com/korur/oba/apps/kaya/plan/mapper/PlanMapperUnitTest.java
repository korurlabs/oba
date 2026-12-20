package com.korur.oba.apps.kaya.plan.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.response.AgentChatInputRef;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.pack.entity.Pack;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.plan.dto.request.AgentPlanReviewDecisionRequest;
import com.korur.oba.apps.kaya.plan.dto.request.PlanFeedbackRequest;
import com.korur.oba.apps.kaya.plan.dto.response.AgentPlanReviewDecisionResponse;
import com.korur.oba.apps.kaya.plan.dto.response.AgentPlanReviewResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanDetailResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackAckResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackDeliveryResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFiltersResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanListResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVerdictResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVersionContentResponse;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVersionDiffResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.AgentPlanReviewTicketResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanHandoffResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanSessionResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanVersionSummaryResponse;
import com.korur.oba.apps.kaya.plan.entity.Plan;
import com.korur.oba.apps.kaya.plan.entity.PlanFeedback;
import com.korur.oba.apps.kaya.plan.entity.PlanVersion;
import com.korur.oba.apps.kaya.plan.enums.AgentPlanReviewDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanKind;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.apps.kaya.plan.enums.PlanVersionSource;
import com.korur.oba.apps.kaya.repository.entity.Repository;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.session.dto.response.SessionHandoffResponse;
import com.korur.oba.apps.kaya.session.entity.Session;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.enums.UserKind;

/**
 * Every response of a plan carries each field the client shows. The feedback of a plan for a reader who may not
 * read the plan user's sessions keeps everything the reviewer wrote. A row of the plans list names the ticket of an
 * agent plan by key and board, and a page of the list reads its names and tickets once. The reviewer agent's verdict
 * is stored like a person's feedback.
 */
@ExtendWith(MockitoExtension.class)
class PlanMapperUnitTest {

    private static final Instant CREATED_AT = Instant.parse("2026-10-25T09:10:00Z");

    private static final Instant DELIVERED_AT = Instant.parse("2026-10-25T09:20:00Z");

    @Mock
    private RepositoryQueryService repositoryQueryService;

    @Mock
    private PackQueryService packQueryService;

    @Mock
    private KayaUserQueryService kayaUserQueryService;

    @Mock
    private AgentTicketReader agentTicketReader;

    private PlanMapper planMapper;

    @BeforeEach
    void setUp() {
        planMapper = new PlanMapper(repositoryQueryService, packQueryService, kayaUserQueryService, agentTicketReader);
    }

    private static Plan aPlan(PlanKind kind, UUID ticketId) {
        return Plan.builder()
                .id(UUID.randomUUID())
                .organizationId(UUID.randomUUID())
                .repositoryId(UUID.randomUUID())
                .kind(kind)
                .path("docs/claude/plans/kaya/07_LOOKUP.md")
                .ticketId(ticketId)
                .title("Change the lookup")
                .feature("lookup")
                .reviewState(PlanReviewState.CHANGES_REQUESTED)
                .latestVersionNumber(3)
                .userId(UUID.randomUUID())
                .openFeedbackCount(2)
                .lastChangedAt(Instant.parse("2026-10-25T10:00:00Z"))
                .build();
    }

    private static PlanVersion aPlanVersion() {
        return PlanVersion.builder()
                .id(UUID.randomUUID())
                .planId(UUID.randomUUID())
                .number(2)
                .source(PlanVersionSource.FILE)
                .content("# Plan\nStep 1")
                .lineCount(2)
                .capturedAt(Instant.parse("2026-10-25T08:00:00Z"))
                .build();
    }

    private static PlanFeedback aDeliveredFeedback() {
        return PlanFeedback.builder()
                .id(UUID.randomUUID())
                .planId(UUID.randomUUID())
                .versionId(UUID.randomUUID())
                .reviewerId(UUID.randomUUID())
                .decision(PlanFeedbackDecision.REQUEST_CHANGES)
                .comment("Split step 3")
                .lineStart(3)
                .lineEnd(4)
                .quote("quoted text")
                .createdAt(CREATED_AT)
                .deliveredAt(DELIVERED_AT)
                .deliveredSessionId("session-of-ada")
                .build();
    }

    private static AgentTicketView aTicket(UUID ticketId, UUID boardId) {
        return new AgentTicketView(ticketId, "KZN-311", "Change the lookup", "Use the new index.",
                AgentTicketStage.TODO, false, boardId, UUID.randomUUID(), false);
    }

    private static Repository aRepository(UUID id, String name) {
        return Repository.builder().id(id).name(name).build();
    }

    private static Pack aPack(UUID id, String name) {
        return Pack.builder().id(id).name(name).build();
    }

    private static PlanReferenceResponse aReference(String name) {
        return new PlanReferenceResponse(UUID.randomUUID(), name, null);
    }

    @Nested
    @DisplayName("Naming a repository, pack, user or reviewer")
    class ToReferenceResponse {

        @Test
        @DisplayName("A reference carries the id and the name, and no user kind")
        void idAndName_areBothCarried() {
            // Arrange: the id of a repository and its name.
            UUID repositoryId = UUID.randomUUID();

            // Act: the reference is built.
            PlanReferenceResponse reference = planMapper.toReferenceResponse(repositoryId, "korurlabs/loop-it");

            // Assert: both are carried, and a repository has no user kind.
            assertEquals(repositoryId, reference.id());
            assertEquals("korurlabs/loop-it", reference.name());
            assertNull(reference.userKind());
        }
    }

    @Nested
    @DisplayName("Building a reference to a user")
    class ToUserReferenceResponse {

        @Test
        @DisplayName("A user reference carries the id, the name and whether the user is an agent")
        void idNameAndKind_areAllCarried() {
            // Arrange: the id of an agent user and its name.
            UUID agentId = UUID.randomUUID();

            // Act: the reference is built.
            PlanReferenceResponse reference = planMapper.toUserReferenceResponse(agentId, "reviewer-agent-1",
                    UserKind.AGENT);

            // Assert: all three are carried.
            assertEquals(agentId, reference.id());
            assertEquals("reviewer-agent-1", reference.name());
            assertEquals(UserKind.AGENT, reference.userKind());
        }
    }

    @Nested
    @DisplayName("Building the rows of a page of the plans list")
    class ToListResponses {

        @Test
        @DisplayName("A row of an agent plan shows every field and names its repository, pack, user and ticket")
        void agentPlanWithTicket_showsEveryFieldAndItsNames() {
            // Arrange: an agent plan of a ticket on a board, about a pack, written by an agent.
            UUID ticketId = UUID.randomUUID();
            UUID boardId = UUID.randomUUID();
            Plan plan = aPlan(PlanKind.AGENT, ticketId);
            plan.setPackId(UUID.randomUUID());
            UUID organizationId = plan.getOrganizationId();
            when(repositoryQueryService.getEntitiesByIds(organizationId, Set.of(plan.getRepositoryId())))
                    .thenReturn(List.of(aRepository(plan.getRepositoryId(), "korurlabs/loop-it")));
            when(packQueryService.getEntitiesByIds(organizationId, Set.of(plan.getPackId())))
                    .thenReturn(List.of(aPack(plan.getPackId(), "Kaya")));
            when(kayaUserQueryService.getDisplayNames(organizationId, Set.of(plan.getUserId())))
                    .thenReturn(Map.of(plan.getUserId(), "oba-agent-1"));
            when(kayaUserQueryService.getKinds(Set.of(plan.getUserId())))
                    .thenReturn(Map.of(plan.getUserId(), UserKind.AGENT));
            when(agentTicketReader.findAllByIds(organizationId, Set.of(ticketId)))
                    .thenReturn(Map.of(ticketId, aTicket(ticketId, boardId)));

            // Act: the page with the plan is mapped to its rows.
            List<PlanListResponse> rows = planMapper.toListResponses(List.of(plan));

            // Assert: every field of the plan is shown, with the names, the user's kind and the ticket's key and board.
            assertEquals(1, rows.size());
            PlanListResponse row = rows.getFirst();
            assertEquals(plan.getId(), row.id());
            assertEquals(PlanKind.AGENT, row.kind());
            assertEquals("Change the lookup", row.title());
            assertEquals(plan.getPath(), row.path());
            assertEquals(ticketId, row.ticketId());
            assertEquals("KZN-311", row.ticketKey());
            assertEquals(boardId, row.ticketBoardId());
            assertEquals(new PlanReferenceResponse(plan.getRepositoryId(), "korurlabs/loop-it", null), row.repository());
            assertEquals(new PlanReferenceResponse(plan.getPackId(), "Kaya", null), row.pack());
            assertEquals(new PlanReferenceResponse(plan.getUserId(), "oba-agent-1", UserKind.AGENT), row.user());
            assertEquals(PlanReviewState.CHANGES_REQUESTED, row.reviewState());
            assertEquals(3, row.latestVersionNumber());
            assertEquals(2, row.openFeedbackCount());
            assertEquals(plan.getLastChangedAt(), row.lastChangedAt());
        }

        @Test
        @DisplayName("A row of a plan without a pack or ticket names neither, and nothing found names nothing")
        void planWithoutPackOrTicket_namesNeither() {
            // Arrange: a spec plan without a pack, whose repository and user are no longer found.
            Plan plan = aPlan(PlanKind.SPEC, null);

            // Act: the page with the plan is mapped to its rows.
            List<PlanListResponse> rows = planMapper.toListResponses(List.of(plan));

            // Assert: no ticket or pack is named; the repository and user keep their ids without a name or kind.
            PlanListResponse row = rows.getFirst();
            assertNull(row.ticketId());
            assertNull(row.ticketKey());
            assertNull(row.ticketBoardId());
            assertNull(row.pack());
            assertEquals(new PlanReferenceResponse(plan.getRepositoryId(), null, null), row.repository());
            assertEquals(new PlanReferenceResponse(plan.getUserId(), null, null), row.user());
        }

        @Test
        @DisplayName("Two plans of one repository and one user read each name once for the page")
        void twoPlansOfOneRepositoryAndUser_readEachNameOnce() {
            // Arrange: two spec plans of the same repository, both written by the same user.
            Plan first = aPlan(PlanKind.SPEC, null);
            Plan second = aPlan(PlanKind.SPEC, null);
            second.setOrganizationId(first.getOrganizationId());
            second.setRepositoryId(first.getRepositoryId());
            second.setUserId(first.getUserId());
            UUID organizationId = first.getOrganizationId();
            when(repositoryQueryService.getEntitiesByIds(organizationId, Set.of(first.getRepositoryId())))
                    .thenReturn(List.of(aRepository(first.getRepositoryId(), "korurlabs/loop-it")));
            when(kayaUserQueryService.getDisplayNames(organizationId, Set.of(first.getUserId())))
                    .thenReturn(Map.of(first.getUserId(), "Ada Lovelace"));
            when(kayaUserQueryService.getKinds(Set.of(first.getUserId())))
                    .thenReturn(Map.of(first.getUserId(), UserKind.HUMAN));

            // Act: the page with both plans is mapped to its rows.
            List<PlanListResponse> rows = planMapper.toListResponses(List.of(first, second));

            // Assert: both rows carry the names, in the page's order, read in one lookup each.
            assertEquals(List.of(first.getId(), second.getId()), rows.stream().map(PlanListResponse::id).toList());
            assertEquals("korurlabs/loop-it", rows.get(1).repository().name());
            assertEquals("Ada Lovelace", rows.get(1).user().name());
            verify(repositoryQueryService).getEntitiesByIds(organizationId, Set.of(first.getRepositoryId()));
            verify(packQueryService).getEntitiesByIds(organizationId, Set.of());
            verify(kayaUserQueryService).getDisplayNames(organizationId, Set.of(first.getUserId()));
            verify(kayaUserQueryService).getKinds(Set.of(first.getUserId()));
            verify(agentTicketReader).findAllByIds(organizationId, Set.of());
        }

        @Test
        @DisplayName("An empty page has no rows")
        void emptyPage_hasNoRows() {
            // Act: an empty page is mapped.
            List<PlanListResponse> rows = planMapper.toListResponses(List.of());

            // Assert: no rows.
            assertTrue(rows.isEmpty());
        }
    }

    @Nested
    @DisplayName("Building the detail of a plan")
    class ToDetailResponse {

        @Test
        @DisplayName("The detail of an agent plan shows every field, its ticket and everything the caller read")
        void agentPlanWithEverything_showsEveryField() {
            // Arrange
            // An agent plan of a ticket, with its names, latest session, versions, feedback, handoffs and chat.
            UUID ticketId = UUID.randomUUID();
            UUID boardId = UUID.randomUUID();
            Plan plan = aPlan(PlanKind.AGENT, ticketId);
            PlanReferenceResponse repository = aReference("korurlabs/loop-it");
            PlanReferenceResponse pack = aReference("Kaya");
            PlanReferenceResponse user = aReference("Ada Lovelace");
            PlanSessionResponse latestSession = new PlanSessionResponse("session-1", "Plan the lookup", false,
                    "feat/x");
            List<PlanVersionSummaryResponse> versions = List.of(
                    new PlanVersionSummaryResponse(1, PlanVersionSource.FILE, "session-1", CREATED_AT, 10));
            List<PlanFeedbackResponse> feedback = List.of(new PlanFeedbackResponse(UUID.randomUUID(), 1,
                    aReference("Bo"), PlanFeedbackDecision.COMMENT, "Nice", null, null, null, CREATED_AT, null, null));
            List<PlanHandoffResponse> handoffs = List.of(new PlanHandoffResponse("handoffs/x/1.md", "DONE", 1, "# 1"));
            List<AgentChatInputRef> chatInputs = List.of(new AgentChatInputRef("Ada", "Keep it small", CREATED_AT));

            // Act: the plan is mapped to its detail.
            PlanDetailResponse detail = planMapper.toDetailResponse(plan, repository, pack, user, latestSession,
                    versions, feedback, handoffs, "handoffs/x/planning.md", true, aTicket(ticketId, boardId),
                    chatInputs);

            // Assert: every field of the plan and everything passed in is shown.
            assertEquals(plan.getId(), detail.id());
            assertEquals(PlanKind.AGENT, detail.kind());
            assertEquals("Change the lookup", detail.title());
            assertEquals(plan.getPath(), detail.path());
            assertEquals(ticketId, detail.ticketId());
            assertEquals("KZN-311", detail.ticketKey());
            assertEquals(boardId, detail.ticketBoardId());
            assertEquals(repository, detail.repository());
            assertEquals(pack, detail.pack());
            assertEquals(user, detail.user());
            assertEquals(PlanReviewState.CHANGES_REQUESTED, detail.reviewState());
            assertEquals(3, detail.latestVersionNumber());
            assertEquals(2, detail.openFeedbackCount());
            assertEquals(plan.getLastChangedAt(), detail.lastChangedAt());
            assertEquals("lookup", detail.feature());
            assertEquals(latestSession, detail.latestSession());
            assertEquals(versions, detail.versions());
            assertEquals(feedback, detail.feedback());
            assertEquals(handoffs, detail.handoffs());
            assertEquals("handoffs/x/planning.md", detail.planningHandoffPath());
            assertTrue(detail.canApprove());
            assertEquals(chatInputs, detail.chatInputs());
        }

        @Test
        @DisplayName("The detail of a plan without a ticket names no ticket key and no board")
        void planWithoutTicket_namesNoTicketKeyOrBoard() {
            // Arrange: a session plan, which has no ticket.
            Plan plan = aPlan(PlanKind.SESSION, null);

            // Act: the plan is mapped to its detail without a ticket.
            PlanDetailResponse detail = planMapper.toDetailResponse(plan, null, null, null, null, List.of(), List.of(),
                    List.of(), null, false, null, List.of());

            // Assert: no ticket is named.
            assertNull(detail.ticketKey());
            assertNull(detail.ticketBoardId());
            assertFalse(detail.canApprove());
        }
    }

    @Nested
    @DisplayName("Showing the latest session of a plan")
    class ToSessionResponse {

        @Test
        @DisplayName("A session shows its Claude Code id, title, whether it ended and its branch")
        void endedSession_showsEveryField() {
            // Arrange: an ended session on a feature branch.
            Session session = Session.builder().sessionId("session-1").title("Plan the lookup").ended(true)
                    .branch("feat/lookup").build();

            // Act: the session is mapped.
            PlanSessionResponse shown = planMapper.toSessionResponse(session);

            // Assert: every field is shown.
            assertEquals("session-1", shown.sessionId());
            assertEquals("Plan the lookup", shown.title());
            assertTrue(shown.ended());
            assertEquals("feat/lookup", shown.branch());
        }
    }

    @Nested
    @DisplayName("Listing a version of a plan")
    class ToVersionSummaryResponse {

        @Test
        @DisplayName("A version shows its number, source, session, capture time and line count")
        void version_showsEveryField() {
            // Arrange: the second version of a plan, captured from a file.
            PlanVersion version = aPlanVersion();

            // Act: the version is mapped with the Claude Code id of its session.
            PlanVersionSummaryResponse summary = planMapper.toVersionSummaryResponse(version, "session-1");

            // Assert: every field is shown.
            assertEquals(2, summary.number());
            assertEquals(PlanVersionSource.FILE, summary.source());
            assertEquals("session-1", summary.sessionId());
            assertEquals(version.getCapturedAt(), summary.capturedAt());
            assertEquals(2, summary.lineCount());
        }
    }

    @Nested
    @DisplayName("Showing the content of a version")
    class ToVersionContentResponse {

        @Test
        @DisplayName("A version's content shows its number and its text")
        void version_showsNumberAndContent() {
            // Arrange: the second version of a plan.
            PlanVersion version = aPlanVersion();

            // Act: the content is mapped.
            PlanVersionContentResponse shown = planMapper.toVersionContentResponse(version);

            // Assert: the number and the text are shown.
            assertEquals(2, shown.number());
            assertEquals("# Plan\nStep 1", shown.content());
        }
    }

    @Nested
    @DisplayName("Showing the diff of a version")
    class ToVersionDiffResponse {

        @Test
        @DisplayName("A version's diff shows its number and the diff")
        void diff_showsNumberAndDiff() {
            // Act: the diff of version two is mapped.
            PlanVersionDiffResponse shown = planMapper.toVersionDiffResponse(2, "-old\n+new");

            // Assert: the number and the diff are shown.
            assertEquals(2, shown.number());
            assertEquals("-old\n+new", shown.diff());
        }
    }

    @Nested
    @DisplayName("Showing feedback on a version")
    class ToFeedbackResponse {

        @Test
        @DisplayName("Feedback shows everything the reviewer wrote, the reviewer, and when and where it was delivered")
        void deliveredFeedback_showsEveryField() {
            // Arrange: delivered feedback on version two by Bo.
            PlanFeedback feedback = aDeliveredFeedback();
            PlanReferenceResponse reviewer = aReference("Bo");

            // Act: the feedback is mapped.
            PlanFeedbackResponse shown = planMapper.toFeedbackResponse(feedback, 2, reviewer);

            // Assert: every field is shown.
            assertEquals(feedback.getId(), shown.id());
            assertEquals(2, shown.versionNumber());
            assertEquals(reviewer, shown.reviewer());
            assertEquals(PlanFeedbackDecision.REQUEST_CHANGES, shown.decision());
            assertEquals("Split step 3", shown.comment());
            assertEquals(3, shown.lineStart());
            assertEquals(4, shown.lineEnd());
            assertEquals("quoted text", shown.quote());
            assertEquals(CREATED_AT, shown.createdAt());
            assertEquals(DELIVERED_AT, shown.deliveredAt());
            assertEquals("session-of-ada", shown.deliveredSessionId());
        }
    }

    @Nested
    @DisplayName("Building feedback without the session that received it")
    class ToFeedbackResponseWithoutDelivery {

        @Test
        @DisplayName("The receiving session is dropped and every other field is kept")
        void deliveredFeedback_dropsOnlyTheDeliveredSessionId() {
            // Arrange: feedback delivered to a session of the plan's user.
            PlanFeedbackResponse feedback = new PlanFeedbackResponse(UUID.randomUUID(), 2, aReference("Bo"),
                    PlanFeedbackDecision.REQUEST_CHANGES, "Split step 3", 3, 4, "quoted text", CREATED_AT,
                    DELIVERED_AT, "session-of-ada");

            // Act: the feedback is mapped for a reader who may not read that session.
            PlanFeedbackResponse withoutDelivery = planMapper.toFeedbackResponseWithoutDelivery(feedback);

            // Assert: only the session is dropped.
            assertNull(withoutDelivery.deliveredSessionId());
            assertEquals(feedback.id(), withoutDelivery.id());
            assertEquals(2, withoutDelivery.versionNumber());
            assertEquals(feedback.reviewer(), withoutDelivery.reviewer());
            assertEquals(PlanFeedbackDecision.REQUEST_CHANGES, withoutDelivery.decision());
            assertEquals("Split step 3", withoutDelivery.comment());
            assertEquals(3, withoutDelivery.lineStart());
            assertEquals(4, withoutDelivery.lineEnd());
            assertEquals("quoted text", withoutDelivery.quote());
            assertEquals(CREATED_AT, withoutDelivery.createdAt());
            assertEquals(DELIVERED_AT, withoutDelivery.deliveredAt());
        }

        @Test
        @DisplayName("Feedback that waits for delivery stays without a session and without a delivery time")
        void waitingFeedback_staysUndelivered() {
            // Arrange: feedback not yet delivered.
            PlanFeedbackResponse feedback = new PlanFeedbackResponse(UUID.randomUUID(), 1, aReference("Bo"),
                    PlanFeedbackDecision.COMMENT, "Nice", null, null, null, CREATED_AT, null, null);

            // Act: the feedback is mapped for a reader who may not read the plan user's sessions.
            PlanFeedbackResponse withoutDelivery = planMapper.toFeedbackResponseWithoutDelivery(feedback);

            // Assert: it stays undelivered.
            assertNull(withoutDelivery.deliveredSessionId());
            assertNull(withoutDelivery.deliveredAt());
            assertEquals("Nice", withoutDelivery.comment());
        }
    }

    @Nested
    @DisplayName("Storing the feedback a person gave")
    class ToFeedbackEntity {

        @Test
        @DisplayName("The feedback stores the plan, version, reviewer and everything the request carried")
        void request_isStoredWithItsPlanVersionAndReviewer() {
            // Arrange: a line comment on version two.
            UUID planId = UUID.randomUUID();
            UUID versionId = UUID.randomUUID();
            UUID reviewerId = UUID.randomUUID();
            PlanFeedbackRequest request = new PlanFeedbackRequest(2, PlanFeedbackDecision.COMMENT, "Name it", 3, 4,
                    "quoted text");

            // Act: the request is mapped to the feedback to store.
            PlanFeedback feedback = planMapper.toFeedbackEntity(planId, versionId, reviewerId, request);

            // Assert: every field is set, and the stored and delivery fields wait for the database and the CLI.
            assertEquals(planId, feedback.getPlanId());
            assertEquals(versionId, feedback.getVersionId());
            assertEquals(reviewerId, feedback.getReviewerId());
            assertEquals(PlanFeedbackDecision.COMMENT, feedback.getDecision());
            assertEquals("Name it", feedback.getComment());
            assertEquals(3, feedback.getLineStart());
            assertEquals(4, feedback.getLineEnd());
            assertEquals("quoted text", feedback.getQuote());
            assertNull(feedback.getId());
            assertNull(feedback.getDeliveredAt());
            assertNull(feedback.getDeliveredSessionId());
        }
    }

    @Nested
    @DisplayName("Showing a handoff of a plan")
    class ToHandoffResponse {

        @Test
        @DisplayName("A handoff shows its path, status, unit number and content")
        void handoff_showsEveryField() {
            // Arrange: the handoff of unit two.
            SessionHandoffResponse handoff = new SessionHandoffResponse("handoffs/x/2.md", "PARTIAL", "# 2",
                    CREATED_AT);

            // Act: the handoff is mapped with its unit number.
            PlanHandoffResponse shown = planMapper.toHandoffResponse(handoff, 2);

            // Assert: every field is shown.
            assertEquals("handoffs/x/2.md", shown.path());
            assertEquals("PARTIAL", shown.status());
            assertEquals(2, shown.unitNumber());
            assertEquals("# 2", shown.content());
        }
    }

    @Nested
    @DisplayName("Offering the filters of the plans list")
    class ToFiltersResponse {

        @Test
        @DisplayName("The filters offer the repositories, packs and users given")
        void filters_offerEveryList() {
            // Arrange: one repository, one pack and one user.
            List<PlanReferenceResponse> repositories = List.of(aReference("korurlabs/loop-it"));
            List<PlanReferenceResponse> packs = List.of(aReference("Kaya"));
            List<PlanReferenceResponse> users = List.of(aReference("Ada Lovelace"));

            // Act: the filters are mapped.
            PlanFiltersResponse filters = planMapper.toFiltersResponse(repositories, packs, users);

            // Assert: each list is offered.
            assertEquals(repositories, filters.repositories());
            assertEquals(packs, filters.packs());
            assertEquals(users, filters.users());
        }
    }

    @Nested
    @DisplayName("Delivering feedback to a session")
    class ToDeliveryResponse {

        @Test
        @DisplayName("A delivery carries the plan's kind, path and latest version and everything the reviewer wrote")
        void feedback_isDeliveredWithItsPlan() {
            // Arrange: feedback by Bo on version two of a spec plan.
            PlanFeedback feedback = aDeliveredFeedback();
            Plan plan = aPlan(PlanKind.SPEC, null);

            // Act: the feedback is mapped for the CLI of a session.
            PlanFeedbackDeliveryResponse delivery = planMapper.toDeliveryResponse(feedback, plan,
                    "https://kaya.example.com/plans/1", 2, "session-1", "Bo");

            // Assert: every field is carried.
            assertEquals(feedback.getId(), delivery.id());
            assertEquals(plan.getId(), delivery.planId());
            assertEquals("https://kaya.example.com/plans/1", delivery.planUrl());
            assertEquals(PlanKind.SPEC, delivery.kind());
            assertEquals(plan.getPath(), delivery.path());
            assertEquals(2, delivery.versionNumber());
            assertEquals(3, delivery.latestVersionNumber());
            assertEquals("session-1", delivery.sessionId());
            assertEquals("Bo", delivery.reviewerName());
            assertEquals(PlanFeedbackDecision.REQUEST_CHANGES, delivery.decision());
            assertEquals("Split step 3", delivery.comment());
            assertEquals(3, delivery.lineStart());
            assertEquals(4, delivery.lineEnd());
            assertEquals("quoted text", delivery.quote());
            assertEquals(CREATED_AT, delivery.createdAt());
        }
    }

    @Nested
    @DisplayName("Acknowledging delivered feedback")
    class ToAckResponse {

        @Test
        @DisplayName("The acknowledgement names the session and how many items it acknowledged")
        void acknowledgement_namesSessionAndCount() {
            // Act: two items acknowledged by a session are mapped.
            PlanFeedbackAckResponse ack = planMapper.toAckResponse("session-1", 2);

            // Assert: the session and the count are named.
            assertEquals("session-1", ack.sessionId());
            assertEquals(2, ack.acknowledged());
        }
    }

    @Nested
    @DisplayName("Showing a session the verdict on its plan")
    class ToVerdictResponse {

        @Test
        @DisplayName("The verdict names the plan, its kind, link, latest version and review state")
        void plan_showsEveryField() {
            // Arrange: a session plan sent back for changes.
            Plan plan = aPlan(PlanKind.SESSION, null);

            // Act: the verdict is mapped with the plan's link.
            PlanVerdictResponse verdict = planMapper.toVerdictResponse(plan, "https://kaya.example.com/plans/1");

            // Assert: every field is shown.
            assertEquals(plan.getId(), verdict.planId());
            assertEquals(PlanKind.SESSION, verdict.kind());
            assertEquals("https://kaya.example.com/plans/1", verdict.planUrl());
            assertEquals(3, verdict.latestVersionNumber());
            assertEquals(PlanReviewState.CHANGES_REQUESTED, verdict.reviewState());
        }
    }

    @Nested
    @DisplayName("Storing the approval a plan's user gave in its session")
    class ToSessionApprovalEntity {

        @Test
        @DisplayName("The approval is stored as delivered to the session that gave it, with no comment or lines")
        void approval_isStoredAsDelivered() {
            // Arrange: the plan's user approved version two in the terminal of its session.
            UUID planId = UUID.randomUUID();
            UUID versionId = UUID.randomUUID();
            UUID reviewerId = UUID.randomUUID();

            // Act: the approval is mapped to the feedback to store.
            PlanFeedback approval = planMapper.toSessionApprovalEntity(planId, versionId, reviewerId, DELIVERED_AT,
                    "session-1");

            // Assert: it approves, counts as delivered to the session, and names no comment, lines or quote.
            assertEquals(planId, approval.getPlanId());
            assertEquals(versionId, approval.getVersionId());
            assertEquals(reviewerId, approval.getReviewerId());
            assertEquals(PlanFeedbackDecision.APPROVE, approval.getDecision());
            assertEquals(DELIVERED_AT, approval.getDeliveredAt());
            assertEquals("session-1", approval.getDeliveredSessionId());
            assertNull(approval.getComment());
            assertNull(approval.getLineStart());
            assertNull(approval.getLineEnd());
            assertNull(approval.getQuote());
        }
    }

    @Nested
    @DisplayName("Showing the reviewer agent a version of an agent plan")
    class ToAgentPlanReviewResponse {

        @Test
        @DisplayName("The version shows its plan, whether it is the latest, its ticket, repository and content")
        void latestVersionWithTicket_showsEveryField() {
            // Arrange: the latest version of an agent plan of a ticket.
            UUID ticketId = UUID.randomUUID();
            Plan plan = aPlan(PlanKind.AGENT, ticketId);
            PlanVersion version = aPlanVersion();

            // Act: the version is mapped for the reviewer agent.
            AgentPlanReviewResponse review = planMapper.toAgentPlanReviewResponse(plan, version, true,
                    aTicket(ticketId, UUID.randomUUID()), "korurlabs/loop-it");

            // Assert: every field is shown, with the ticket's key, title and description.
            assertEquals(plan.getId(), review.planId());
            assertEquals(version.getId(), review.versionId());
            assertTrue(review.latest());
            assertEquals(PlanReviewState.CHANGES_REQUESTED, review.reviewState());
            assertEquals("KZN-311", review.ticket().key());
            assertEquals("Change the lookup", review.ticket().title());
            assertEquals("Use the new index.", review.ticket().description());
            assertEquals("korurlabs/loop-it", review.repository());
            assertEquals("# Plan\nStep 1", review.content());
        }

        @Test
        @DisplayName("A version whose ticket was removed names no ticket")
        void removedTicket_namesNoTicket() {
            // Arrange: an older version of an agent plan whose ticket row was removed.
            Plan plan = aPlan(PlanKind.AGENT, UUID.randomUUID());

            // Act: the version is mapped without a ticket.
            AgentPlanReviewResponse review = planMapper.toAgentPlanReviewResponse(plan, aPlanVersion(), false, null,
                    "korurlabs/loop-it");

            // Assert: no ticket is named and the version is not the latest.
            assertNull(review.ticket());
            assertFalse(review.latest());
        }
    }

    @Nested
    @DisplayName("Showing the reviewer agent the ticket of a plan")
    class ToAgentPlanReviewTicketResponse {

        @Test
        @DisplayName("The ticket shows its key, title and description")
        void ticket_showsEveryField() {
            // Act: a ticket is mapped for the reviewer agent.
            AgentPlanReviewTicketResponse ticket = planMapper.toAgentPlanReviewTicketResponse(
                    aTicket(UUID.randomUUID(), UUID.randomUUID()));

            // Assert: every field is shown.
            assertEquals("KZN-311", ticket.key());
            assertEquals("Change the lookup", ticket.title());
            assertEquals("Use the new index.", ticket.description());
        }
    }

    @Nested
    @DisplayName("Turning the reviewer agent's verdict into feedback")
    class ToFeedbackRequest {

        @Test
        @DisplayName("A request for changes becomes the person's decision of the same name, with a stripped comment")
        void requestChanges_becomesTheSameDecisionWithAStrippedComment() {
            // Arrange: the reviewer agent sent version two back with a padded comment.
            AgentPlanReviewDecisionRequest request = new AgentPlanReviewDecisionRequest(UUID.randomUUID(),
                    UUID.randomUUID(), AgentPlanReviewDecision.REQUEST_CHANGES, "  Split step 3  ");

            // Act: the verdict is mapped to feedback.
            PlanFeedbackRequest feedback = planMapper.toFeedbackRequest(request, 2);

            // Assert: the decision and version are kept, the comment is stripped, and no lines are named.
            assertEquals(2, feedback.versionNumber());
            assertEquals(PlanFeedbackDecision.REQUEST_CHANGES, feedback.decision());
            assertEquals("Split step 3", feedback.comment());
            assertNull(feedback.lineStart());
            assertNull(feedback.lineEnd());
            assertNull(feedback.quote());
        }

        @Test
        @DisplayName("An approval with a blank comment becomes an approval without a comment")
        void approvalWithBlankComment_becomesAnApprovalWithoutComment() {
            // Arrange: the reviewer agent approved version two without words.
            AgentPlanReviewDecisionRequest request = new AgentPlanReviewDecisionRequest(UUID.randomUUID(),
                    UUID.randomUUID(), AgentPlanReviewDecision.APPROVE, "   ");

            // Act: the verdict is mapped to feedback.
            PlanFeedbackRequest feedback = planMapper.toFeedbackRequest(request, 2);

            // Assert: it approves and carries no comment.
            assertEquals(PlanFeedbackDecision.APPROVE, feedback.decision());
            assertNull(feedback.comment());
        }

        @Test
        @DisplayName("A request without a verdict carries no decision, so the plan's own checks refuse it")
        void noVerdict_carriesNoDecision() {
            // Arrange: a request that names no verdict.
            AgentPlanReviewDecisionRequest request = new AgentPlanReviewDecisionRequest(UUID.randomUUID(),
                    UUID.randomUUID(), null, null);

            // Act: the request is mapped to feedback.
            PlanFeedbackRequest feedback = planMapper.toFeedbackRequest(request, 2);

            // Assert: no decision and no comment are carried.
            assertNull(feedback.decision());
            assertNull(feedback.comment());
        }
    }

    @Nested
    @DisplayName("Answering the reviewer agent's verdict")
    class ToAgentPlanReviewDecisionResponse {

        @Test
        @DisplayName("The answer names the plan, version and stored feedback, with the verdict the agent gave")
        void storedVerdict_namesEveryField() {
            // Arrange: the stored feedback of a request for changes.
            PlanFeedback feedback = aDeliveredFeedback();

            // Act: the answer is mapped.
            AgentPlanReviewDecisionResponse answer = planMapper.toAgentPlanReviewDecisionResponse(feedback,
                    AgentPlanReviewDecision.REQUEST_CHANGES);

            // Assert: every field is named.
            assertEquals(feedback.getPlanId(), answer.planId());
            assertEquals(feedback.getVersionId(), answer.versionId());
            assertEquals(AgentPlanReviewDecision.REQUEST_CHANGES, answer.decision());
            assertEquals(feedback.getId(), answer.feedbackId());
        }
    }
}
