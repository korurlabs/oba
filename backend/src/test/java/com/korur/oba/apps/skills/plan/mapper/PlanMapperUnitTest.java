package com.korur.oba.apps.skills.plan.mapper;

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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.dto.response.AgentChatInputRef;
import com.korur.oba.apps.skills.agentwork.service.AgentChatInputQueryService;
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.identity.service.impl.SkillsUserQueryServiceImpl;
import com.korur.oba.apps.skills.pack.entity.Pack;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.plan.dto.request.AgentPlanReviewDecisionRequest;
import com.korur.oba.apps.skills.plan.dto.request.PlanFeedbackRequest;
import com.korur.oba.apps.skills.plan.dto.response.AgentPlanReviewDecisionResponse;
import com.korur.oba.apps.skills.plan.dto.response.AgentPlanReviewResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanDetailResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackAckResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackDeliveryResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanFiltersResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanListResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanVerdictResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanVersionContentResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanVersionDiffResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.AgentPlanReviewTicketResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanHandoffResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanSessionResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanVersionSummaryResponse;
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.entity.PlanFeedback;
import com.korur.oba.apps.skills.plan.entity.PlanVersion;
import com.korur.oba.apps.skills.plan.enums.AgentPlanReviewDecision;
import com.korur.oba.apps.skills.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;
import com.korur.oba.apps.skills.plan.enums.PlanVersionSource;
import com.korur.oba.apps.skills.repository.entity.Repository;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.skills.session.dto.response.SessionHandoffResponse;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.apps.skills.session.service.SessionQueryService;
import com.korur.oba.apps.skills.version.helper.UnifiedDiff;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Every response of a plan carries each field the client shows. The mapper names repositories, packs, users and
 * reviewers itself, once per page or plan, and the page of a plan names a session only where the reader may read
 * it. A row of the plans list names the ticket of an agent plan by key and board. The reviewer agent's verdict is
 * stored like a person's feedback.
 */
@ExtendWith(MockitoExtension.class)
class PlanMapperUnitTest {

    private static final Instant CREATED_AT = Instant.parse("2026-10-25T09:10:00Z");

    private static final Instant DELIVERED_AT = Instant.parse("2026-10-25T09:20:00Z");

    // The web app's origin ends in a slash, which a plan's page link must not double.
    private static final DeliveryProposalProperties WEB_APP = new DeliveryProposalProperties("https://skills.example.com/");

    @Mock
    private RepositoryQueryService repositoryQueryService;

    @Mock
    private PackQueryService packQueryService;

    @Mock
    private SkillsUserQueryService skillsUserQueryService;

    @Mock
    private AgentTicketReader agentTicketReader;

    @Mock
    private AgentChatInputQueryService agentChatInputQueryService;

    @Mock
    private SessionQueryService sessionQueryService;

    private PlanMapper planMapper;

    @BeforeEach
    void setUp() {
        planMapper = new PlanMapper(repositoryQueryService, packQueryService, skillsUserQueryService, agentTicketReader,
                agentChatInputQueryService, sessionQueryService, WEB_APP);
    }

    private static Plan aPlan(PlanKind kind, UUID ticketId) {
        return Plan.builder()
                .id(UUID.randomUUID())
                .organizationId(UUID.randomUUID())
                .repositoryId(UUID.randomUUID())
                .kind(kind)
                .path("docs/claude/plans/skills/07_LOOKUP.md")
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

    private static Session aSession(UUID userId) {
        return Session.builder()
                .id(UUID.randomUUID())
                .sessionId("session-1")
                .userId(userId)
                .title("Plan the lookup")
                .ended(true)
                .branch("feat/lookup")
                .build();
    }

    @Nested
    @DisplayName("Building the rows of a page of the plans list")
    class ToListResponses {

        @Test
        @DisplayName("A person who left keeps their name and kind on the plans they wrote")
        void authorWhoLeft_keepsNameAndKind() {
            // Arrange: a plan whose author was deleted since, read through the user lookup itself, which finds
            // deleted users too.
            Plan plan = aPlan(PlanKind.SPEC, null);
            User authorWhoLeft = User.builder().id(plan.getUserId()).kind(UserKind.HUMAN).email("ada@example.com")
                    .profile(UserProfile.builder().firstName("Ada").lastName("Lovelace").build()).build();
            authorWhoLeft.setDeleted(true);
            UserQueryService userQueryService = mock(UserQueryService.class);
            when(userQueryService.getUserEntitiesByIdsIncludingDeleted(plan.getOrganizationId(),
                    Set.of(plan.getUserId())))
                    .thenReturn(List.of(authorWhoLeft));
            SkillsUserQueryService userLookup = new SkillsUserQueryServiceImpl(userQueryService,
                    mock(OrganizationMemberQueryService.class), mock(LoggingService.class));
            PlanMapper mapperOverTheUserLookup = new PlanMapper(repositoryQueryService, packQueryService, userLookup,
                    agentTicketReader, agentChatInputQueryService, sessionQueryService, WEB_APP);

            // Act
            List<PlanListResponse> rows = mapperOverTheUserLookup.toListResponses(List.of(plan));

            // Assert: the author is still named and still marked as a person.
            assertEquals(new PlanReferenceResponse(plan.getUserId(), "Ada Lovelace", UserKind.HUMAN),
                    rows.getFirst().user());
        }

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
                    .thenReturn(List.of(aPack(plan.getPackId(), "Skills")));
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, Set.of(plan.getUserId())))
                    .thenReturn(Map.of(plan.getUserId(), "oba-agent-1"));
            when(skillsUserQueryService.getKinds(organizationId, Set.of(plan.getUserId())))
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
            assertEquals(new PlanReferenceResponse(plan.getPackId(), "Skills", null), row.pack());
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
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, Set.of(first.getUserId())))
                    .thenReturn(Map.of(first.getUserId(), "Ada Lovelace"));
            when(skillsUserQueryService.getKinds(organizationId, Set.of(first.getUserId())))
                    .thenReturn(Map.of(first.getUserId(), UserKind.HUMAN));

            // Act: the page with both plans is mapped to its rows.
            List<PlanListResponse> rows = planMapper.toListResponses(List.of(first, second));

            // Assert: both rows carry the names, in the page's order, read in one lookup each.
            assertEquals(2, rows.size());
            assertEquals(first.getId(), rows.get(0).id());
            assertEquals(second.getId(), rows.get(1).id());
            assertEquals("korurlabs/loop-it", rows.get(1).repository().name());
            assertEquals("Ada Lovelace", rows.get(1).user().name());
            verify(repositoryQueryService).getEntitiesByIds(organizationId, Set.of(first.getRepositoryId()));
            verify(packQueryService).getEntitiesByIds(organizationId, Set.of());
            verify(skillsUserQueryService).getDisplayNamesIncludingDeleted(organizationId, Set.of(first.getUserId()));
            verify(skillsUserQueryService).getKinds(organizationId, Set.of(first.getUserId()));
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
    @DisplayName("Building the page of a plan")
    class ToDetailResponse {

        private final SessionReaderInternal readsEverySession = new SessionReaderInternal(true, Set.of());

        @Test
        @DisplayName("The page of an agent plan shows every field, its ticket, its sessions and what people asked")
        void agentPlanWithEverything_showsEveryField() {
            // Arrange: an agent plan of a ticket with one version, delivered feedback of Bo and a handoff of unit 2,
            // read by a reader of every session.
            UUID ticketId = UUID.randomUUID();
            UUID boardId = UUID.randomUUID();
            Plan plan = aPlan(PlanKind.AGENT, ticketId);
            UUID organizationId = plan.getOrganizationId();
            Session session = aSession(plan.getUserId());
            plan.setLatestSessionId(session.getId());
            PlanVersion version = aPlanVersion();
            version.setSessionId(session.getId());
            PlanFeedback feedback = aDeliveredFeedback();
            feedback.setVersionId(version.getId());
            UUID reviewerId = feedback.getReviewerId();
            SessionHandoffResponse handoff = new SessionHandoffResponse("lookup/backend/api.md", "DONE",
                    "# API\n\n## Scope given\n\nTask: unit 2 of the spec.\n", CREATED_AT);
            List<AgentChatInputRef> chatInputs = List.of(new AgentChatInputRef("Ada", "Keep it small", CREATED_AT));
            when(repositoryQueryService.getEntityById(organizationId, plan.getRepositoryId()))
                    .thenReturn(aRepository(plan.getRepositoryId(), "korurlabs/loop-it"));
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId,
                    Set.of(plan.getUserId(), reviewerId)))
                    .thenReturn(Map.of(plan.getUserId(), "oba-agent-1", reviewerId, "Bo"));
            when(skillsUserQueryService.getKinds(organizationId, Set.of(plan.getUserId(), reviewerId)))
                    .thenReturn(Map.of(plan.getUserId(), UserKind.AGENT, reviewerId, UserKind.HUMAN));
            when(agentTicketReader.findAllByIds(organizationId, List.of(ticketId)))
                    .thenReturn(Map.of(ticketId, aTicket(ticketId, boardId)));
            when(agentChatInputQueryService.findNewestChatInputs(organizationId, ticketId)).thenReturn(chatInputs);
            when(sessionQueryService.findEntitiesByIds(organizationId, Set.of(session.getId())))
                    .thenReturn(Map.of(session.getId(), session));
            when(sessionQueryService.findFeatureHandoffs(readsEverySession, organizationId, plan.getRepositoryId(),
                    "lookup")).thenReturn(List.of(handoff));

            // Act: the plan is mapped to its page for a reader who may approve it.
            PlanDetailResponse detail = planMapper.toDetailResponse(plan, List.of(version), List.of(feedback),
                    readsEverySession, true);

            // Assert: every field is shown, with the names and kinds, the ticket, the sessions and the handoff's unit.
            assertEquals(plan.getId(), detail.id());
            assertEquals(PlanKind.AGENT, detail.kind());
            assertEquals("Change the lookup", detail.title());
            assertEquals(plan.getPath(), detail.path());
            assertEquals(ticketId, detail.ticketId());
            assertEquals("KZN-311", detail.ticketKey());
            assertEquals(boardId, detail.ticketBoardId());
            assertEquals(new PlanReferenceResponse(plan.getRepositoryId(), "korurlabs/loop-it", null),
                    detail.repository());
            assertNull(detail.pack());
            assertEquals(new PlanReferenceResponse(plan.getUserId(), "oba-agent-1", UserKind.AGENT), detail.user());
            assertEquals(PlanReviewState.CHANGES_REQUESTED, detail.reviewState());
            assertEquals(3, detail.latestVersionNumber());
            assertEquals(2, detail.openFeedbackCount());
            assertEquals(plan.getLastChangedAt(), detail.lastChangedAt());
            assertEquals("lookup", detail.feature());
            assertEquals(new PlanSessionResponse("session-1", "Plan the lookup", true, "feat/lookup"),
                    detail.latestSession());
            assertEquals(List.of(new PlanVersionSummaryResponse(2, PlanVersionSource.FILE, "session-1",
                    version.getCapturedAt(), 2)), detail.versions());
            assertEquals(List.of(new PlanFeedbackResponse(feedback.getId(), 2,
                    new PlanReferenceResponse(reviewerId, "Bo", UserKind.HUMAN), PlanFeedbackDecision.REQUEST_CHANGES,
                    "Split step 3", 3, 4, "quoted text", CREATED_AT, DELIVERED_AT, "session-of-ada")), detail.feedback());
            assertEquals(List.of(new PlanHandoffResponse("lookup/backend/api.md", "DONE", 2, handoff.content())),
                    detail.handoffs());
            assertNull(detail.planningHandoffPath());
            assertTrue(detail.canApprove());
            assertEquals(chatInputs, detail.chatInputs());
        }

        @Test
        @DisplayName("A reader of none of the plan's sessions sees the plan without any of its sessions")
        void readerOfOtherSessions_seesNoSessionOfThePlan() {
            // Arrange: a session plan whose version a session of its user wrote and whose feedback that session
            // received, read by a member who reads only the sessions of someone else.
            Plan plan = aPlan(PlanKind.SESSION, null);
            plan.setFeature(null);
            UUID organizationId = plan.getOrganizationId();
            Session session = aSession(plan.getUserId());
            plan.setLatestSessionId(session.getId());
            PlanVersion version = aPlanVersion();
            version.setSessionId(session.getId());
            PlanFeedback feedback = aDeliveredFeedback();
            feedback.setVersionId(version.getId());
            SessionReaderInternal readsOtherSessions = new SessionReaderInternal(false, Set.of(UUID.randomUUID()));
            when(repositoryQueryService.getEntityById(organizationId, plan.getRepositoryId()))
                    .thenReturn(aRepository(plan.getRepositoryId(), "korurlabs/loop-it"));
            when(sessionQueryService.findEntitiesByIds(organizationId, Set.of(session.getId())))
                    .thenReturn(Map.of(session.getId(), session));

            // Act: the plan is mapped to its page for that reader, who may not approve it.
            PlanDetailResponse detail = planMapper.toDetailResponse(plan, List.of(version), List.of(feedback),
                    readsOtherSessions, false);

            // Assert: no session is named, the feedback keeps when it was delivered, and no handoff is read.
            assertNull(detail.latestSession());
            assertNull(detail.versions().getFirst().sessionId());
            assertNull(detail.feedback().getFirst().deliveredSessionId());
            assertEquals(DELIVERED_AT, detail.feedback().getFirst().deliveredAt());
            assertTrue(detail.handoffs().isEmpty());
            assertFalse(detail.canApprove());
            verify(sessionQueryService, never()).findFeatureHandoffs(any(), any(), any(), any());
        }

        @Test
        @DisplayName("The page of a spec about a pack names the pack and the planning handoff that names the spec")
        void specAboutAPack_namesThePackAndItsPlanningHandoff() {
            // Arrange: a spec about a pack, without versions or feedback, whose feature's planning handoff names
            // the spec's path.
            Plan plan = aPlan(PlanKind.SPEC, null);
            plan.setPackId(UUID.randomUUID());
            UUID organizationId = plan.getOrganizationId();
            SessionHandoffResponse planning = new SessionHandoffResponse("lookup/planning.md", "DONE",
                    "Spec: " + plan.getPath(), CREATED_AT);
            when(repositoryQueryService.getEntityById(organizationId, plan.getRepositoryId()))
                    .thenReturn(aRepository(plan.getRepositoryId(), "korurlabs/loop-it"));
            when(packQueryService.getEntityById(organizationId, plan.getPackId()))
                    .thenReturn(aPack(plan.getPackId(), "Skills"));
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, Set.of(plan.getUserId())))
                    .thenReturn(Map.of(plan.getUserId(), "Ada Lovelace"));
            when(skillsUserQueryService.getKinds(organizationId, Set.of(plan.getUserId())))
                    .thenReturn(Map.of(plan.getUserId(), UserKind.HUMAN));
            when(sessionQueryService.findFeatureHandoffs(readsEverySession, organizationId, plan.getRepositoryId(),
                    "lookup")).thenReturn(List.of(planning));

            // Act: the spec is mapped to its page.
            PlanDetailResponse detail = planMapper.toDetailResponse(plan, List.of(), List.of(), readsEverySession,
                    true);

            // Assert: the pack and the planning handoff are named; no ticket, input or unit is.
            assertEquals(new PlanReferenceResponse(plan.getPackId(), "Skills", null), detail.pack());
            assertEquals(new PlanReferenceResponse(plan.getUserId(), "Ada Lovelace", UserKind.HUMAN), detail.user());
            assertEquals("lookup/planning.md", detail.planningHandoffPath());
            assertNull(detail.handoffs().getFirst().unitNumber());
            assertNull(detail.ticketKey());
            assertNull(detail.ticketBoardId());
            assertTrue(detail.chatInputs().isEmpty());
            verifyNoInteractions(agentTicketReader, agentChatInputQueryService);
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
    @DisplayName("Showing the diff of a plan's first version")
    class ToFirstVersionDiffResponse {

        @Test
        @DisplayName("The first version shows its number and an empty diff, since no version came before it")
        void firstVersion_showsAnEmptyDiff() {
            // Arrange: the first version of a plan.
            PlanVersion firstVersion = PlanVersion.builder().id(UUID.randomUUID()).number(1).content("# Plan").build();

            // Act: its diff is mapped.
            PlanVersionDiffResponse shown = planMapper.toFirstVersionDiffResponse(firstVersion);

            // Assert: the number and an empty diff are shown.
            assertEquals(1, shown.number());
            assertEquals("", shown.diff());
        }
    }

    @Nested
    @DisplayName("Showing the diff of a version against the one before it")
    class ToVersionDiffResponse {

        @Test
        @DisplayName("A spec's diff names the spec's file and shows the lines changed since the version before")
        void specVersion_showsTheChangeUnderItsFile() {
            // Arrange: version two of a spec changes one line of version one.
            Plan spec = aPlan(PlanKind.SPEC, null);
            PlanVersion first = PlanVersion.builder().id(UUID.randomUUID()).number(1).content("old\n").build();
            PlanVersion second = PlanVersion.builder().id(UUID.randomUUID()).number(2).content("new\n").build();

            // Act: the diff of version two is mapped.
            PlanVersionDiffResponse shown = planMapper.toVersionDiffResponse(spec, second, first);

            // Assert: version two's number, and the diff of the spec's file from the old line to the new one.
            assertEquals(2, shown.number());
            assertEquals(UnifiedDiff.diff("docs/claude/plans/skills/07_LOOKUP.md", "old\n", "new\n"), shown.diff());
            assertTrue(shown.diff().contains("docs/claude/plans/skills/07_LOOKUP.md"));
            assertTrue(shown.diff().contains("-old"));
            assertTrue(shown.diff().contains("+new"));
        }

        @Test
        @DisplayName("A session plan has no file of its own, so its diff names the session plan file")
        void sessionPlanVersion_namesTheSessionPlanFile() {
            // Arrange: version two of a session plan changes one line of version one.
            Plan sessionPlan = aPlan(PlanKind.SESSION, null);
            PlanVersion first = PlanVersion.builder().id(UUID.randomUUID()).number(1).content("old\n").build();
            PlanVersion second = PlanVersion.builder().id(UUID.randomUUID()).number(2).content("new\n").build();

            // Act: the diff of version two is mapped.
            PlanVersionDiffResponse shown = planMapper.toVersionDiffResponse(sessionPlan, second, first);

            // Assert: the diff names the session plan file, not the plan's stored path.
            assertEquals(UnifiedDiff.diff("session-plan.md", "old\n", "new\n"), shown.diff());
            assertFalse(shown.diff().contains("07_LOOKUP.md"));
        }
    }

    @Nested
    @DisplayName("Showing feedback a reviewer just gave")
    class ToFeedbackResponse {

        @Test
        @DisplayName("Feedback shows everything the reviewer wrote, its version, the reviewer and its delivery")
        void deliveredFeedback_showsEveryField() {
            // Arrange: delivered feedback of Bo, a person without a profile name, on version two.
            PlanFeedback feedback = aDeliveredFeedback();
            User reviewer = User.builder().id(feedback.getReviewerId()).email("bo@example.com").kind(UserKind.HUMAN)
                    .build();
            when(skillsUserQueryService.getEntityById(feedback.getReviewerId())).thenReturn(reviewer);

            // Act: the feedback is mapped with its version.
            PlanFeedbackResponse shown = planMapper.toFeedbackResponse(feedback, aPlanVersion());

            // Assert: every field is shown, the reviewer by display name and kind.
            assertEquals(feedback.getId(), shown.id());
            assertEquals(2, shown.versionNumber());
            assertEquals(new PlanReferenceResponse(feedback.getReviewerId(), "bo@example.com", UserKind.HUMAN),
                    shown.reviewer());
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
    @DisplayName("Listing every feedback item of a plan")
    class ToFeedbackResponses {

        @Test
        @DisplayName("Each item names its version and its reviewer, read once for the plan, and its receiving session")
        void feedbackOfTwoReviewers_namesEachAndKeepsTheirSessions() {
            // Arrange: Bo commented on version one, and the reviewer agent sent version two back, which a session
            // received.
            Plan plan = aPlan(PlanKind.AGENT, UUID.randomUUID());
            UUID organizationId = plan.getOrganizationId();
            PlanVersion first = PlanVersion.builder().id(UUID.randomUUID()).number(1).build();
            PlanVersion second = aPlanVersion();
            UUID boId = UUID.randomUUID();
            PlanFeedback comment = PlanFeedback.builder().id(UUID.randomUUID()).versionId(first.getId())
                    .reviewerId(boId).decision(PlanFeedbackDecision.COMMENT).comment("Nice").createdAt(CREATED_AT)
                    .build();
            PlanFeedback changes = aDeliveredFeedback();
            changes.setVersionId(second.getId());
            UUID agentId = changes.getReviewerId();
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, Set.of(boId, agentId)))
                    .thenReturn(Map.of(boId, "Bo", agentId, "reviewer-agent-1"));
            when(skillsUserQueryService.getKinds(organizationId, Set.of(boId, agentId)))
                    .thenReturn(Map.of(boId, UserKind.HUMAN, agentId, UserKind.AGENT));

            // Act: the plan's feedback is mapped.
            List<PlanFeedbackResponse> items = planMapper.toFeedbackResponses(plan, List.of(first, second),
                    List.of(comment, changes));

            // Assert: both items in order, each with every field, the receiving session included.
            assertEquals(2, items.size());
            assertEquals(new PlanFeedbackResponse(comment.getId(), 1,
                    new PlanReferenceResponse(boId, "Bo", UserKind.HUMAN), PlanFeedbackDecision.COMMENT, "Nice", null,
                    null, null, CREATED_AT, null, null), items.get(0));
            assertEquals(new PlanFeedbackResponse(changes.getId(), 2,
                    new PlanReferenceResponse(agentId, "reviewer-agent-1", UserKind.AGENT),
                    PlanFeedbackDecision.REQUEST_CHANGES, "Split step 3", 3, 4, "quoted text", CREATED_AT,
                    DELIVERED_AT, "session-of-ada"), items.get(1));
        }

        @Test
        @DisplayName("A reviewer who gave two items is read once for the plan, by name and by kind")
        void oneReviewerTwice_isReadOnce() {
            // Arrange: Bo commented on version one and sent version two back.
            Plan plan = aPlan(PlanKind.SPEC, null);
            UUID organizationId = plan.getOrganizationId();
            PlanVersion first = PlanVersion.builder().id(UUID.randomUUID()).number(1).build();
            PlanVersion second = aPlanVersion();
            UUID boId = UUID.randomUUID();
            PlanFeedback comment = PlanFeedback.builder().id(UUID.randomUUID()).versionId(first.getId())
                    .reviewerId(boId).decision(PlanFeedbackDecision.COMMENT).comment("Nice").createdAt(CREATED_AT)
                    .build();
            PlanFeedback changes = aDeliveredFeedback();
            changes.setVersionId(second.getId());
            changes.setReviewerId(boId);
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, Set.of(boId)))
                    .thenReturn(Map.of(boId, "Bo"));
            when(skillsUserQueryService.getKinds(organizationId, Set.of(boId))).thenReturn(Map.of(boId, UserKind.HUMAN));

            // Act: the plan's feedback is mapped.
            List<PlanFeedbackResponse> items = planMapper.toFeedbackResponses(plan, List.of(first, second),
                    List.of(comment, changes));

            // Assert: both items name Bo, whose name and kind were each read once.
            assertEquals(new PlanReferenceResponse(boId, "Bo", UserKind.HUMAN), items.get(0).reviewer());
            assertEquals(new PlanReferenceResponse(boId, "Bo", UserKind.HUMAN), items.get(1).reviewer());
            verify(skillsUserQueryService).getDisplayNamesIncludingDeleted(organizationId, Set.of(boId));
            verify(skillsUserQueryService).getKinds(organizationId, Set.of(boId));
        }

        @Test
        @DisplayName("A plan without feedback has no items")
        void planWithoutFeedback_hasNoItems() {
            // Arrange: a plan with one version and no feedback.
            Plan plan = aPlan(PlanKind.SPEC, null);

            // Act: the plan's feedback is mapped.
            List<PlanFeedbackResponse> items = planMapper.toFeedbackResponses(plan, List.of(aPlanVersion()),
                    List.of());

            // Assert: no items.
            assertTrue(items.isEmpty());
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
    @DisplayName("Offering the filters of the plans list")
    class ToFiltersResponse {

        @Test
        @DisplayName("The options name the plans' repositories, packs and users, by name with unknown names last")
        void plansOfTwoRepositories_offerTheirOptionsByName() {
            // Arrange: two plans in "village" by Bo and by an agent, and a spec about the pack "Skills" by Ada in a
            // repository no longer found.
            Plan first = aPlan(PlanKind.SESSION, null);
            UUID organizationId = first.getOrganizationId();
            Plan second = aPlan(PlanKind.AGENT, UUID.randomUUID());
            second.setOrganizationId(organizationId);
            second.setRepositoryId(first.getRepositoryId());
            Plan third = aPlan(PlanKind.SPEC, null);
            third.setOrganizationId(organizationId);
            third.setPackId(UUID.randomUUID());
            when(repositoryQueryService.getEntitiesByIds(organizationId,
                    Set.of(first.getRepositoryId(), third.getRepositoryId())))
                    .thenReturn(List.of(aRepository(first.getRepositoryId(), "village")));
            when(packQueryService.getEntitiesByIds(organizationId, Set.of(third.getPackId())))
                    .thenReturn(List.of(aPack(third.getPackId(), "Skills")));
            Set<UUID> userIds = Set.of(first.getUserId(), second.getUserId(), third.getUserId());
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, userIds)).thenReturn(Map.of(
                    first.getUserId(), "Bo", second.getUserId(), "oba-agent-1", third.getUserId(), "Ada"));
            when(skillsUserQueryService.getKinds(organizationId, userIds)).thenReturn(Map.of(
                    first.getUserId(), UserKind.HUMAN, second.getUserId(), UserKind.AGENT,
                    third.getUserId(), UserKind.HUMAN));

            // Act: the plans are mapped to the filter options.
            PlanFiltersResponse options = planMapper.toFiltersResponse(List.of(first, second, third));

            // Assert: each option once, by name, the unknown repository last, and every user with its kind.
            assertEquals(List.of(new PlanReferenceResponse(first.getRepositoryId(), "village", null),
                    new PlanReferenceResponse(third.getRepositoryId(), null, null)), options.repositories());
            assertEquals(List.of(new PlanReferenceResponse(third.getPackId(), "Skills", null)), options.packs());
            assertEquals(List.of(new PlanReferenceResponse(third.getUserId(), "Ada", UserKind.HUMAN),
                    new PlanReferenceResponse(first.getUserId(), "Bo", UserKind.HUMAN),
                    new PlanReferenceResponse(second.getUserId(), "oba-agent-1", UserKind.AGENT)), options.users());
        }

        @Test
        @DisplayName("A user of two plans is one option, read once by name and by kind")
        void oneUserOfTwoPlans_isOneOptionReadOnce() {
            // Arrange: two session plans of one repository, both written by Bo.
            Plan first = aPlan(PlanKind.SESSION, null);
            UUID organizationId = first.getOrganizationId();
            Plan second = aPlan(PlanKind.SESSION, null);
            second.setOrganizationId(organizationId);
            second.setRepositoryId(first.getRepositoryId());
            second.setUserId(first.getUserId());
            when(repositoryQueryService.getEntitiesByIds(organizationId, Set.of(first.getRepositoryId())))
                    .thenReturn(List.of(aRepository(first.getRepositoryId(), "village")));
            when(skillsUserQueryService.getDisplayNamesIncludingDeleted(organizationId, Set.of(first.getUserId())))
                    .thenReturn(Map.of(first.getUserId(), "Bo"));
            when(skillsUserQueryService.getKinds(organizationId, Set.of(first.getUserId())))
                    .thenReturn(Map.of(first.getUserId(), UserKind.HUMAN));

            // Act: the plans are mapped to the filter options.
            PlanFiltersResponse options = planMapper.toFiltersResponse(List.of(first, second));

            // Assert: Bo is one option, whose name and kind were each read once.
            assertEquals(List.of(new PlanReferenceResponse(first.getUserId(), "Bo", UserKind.HUMAN)), options.users());
            assertEquals(List.of(new PlanReferenceResponse(first.getRepositoryId(), "village", null)),
                    options.repositories());
            verify(skillsUserQueryService).getDisplayNamesIncludingDeleted(organizationId, Set.of(first.getUserId()));
            verify(skillsUserQueryService).getKinds(organizationId, Set.of(first.getUserId()));
        }

        @Test
        @DisplayName("No plans offer no options")
        void noPlans_offerNoOptions() {
            // Act: an empty list of plans is mapped to the filter options.
            PlanFiltersResponse options = planMapper.toFiltersResponse(List.of());

            // Assert: every list is empty.
            assertTrue(options.repositories().isEmpty());
            assertTrue(options.packs().isEmpty());
            assertTrue(options.users().isEmpty());
        }
    }

    @Nested
    @DisplayName("Delivering feedback to a session")
    class ToDeliveryResponses {

        @Test
        @DisplayName("A delivery carries the plan's kind, path, page and latest version, the receiving session, the "
                + "reviewer's name and everything the reviewer wrote")
        void feedback_isDeliveredWithItsPlanSessionAndReviewer() {
            // Arrange: feedback by Bo on version two of a spec plan whose latest version a session of its user wrote.
            Plan plan = aPlan(PlanKind.SPEC, null);
            Session latestSession = aSession(plan.getUserId());
            plan.setLatestSessionId(latestSession.getId());
            PlanVersion version = aPlanVersion();
            PlanFeedback feedback = aDeliveredFeedback();
            feedback.setPlanId(plan.getId());
            feedback.setVersionId(version.getId());
            User bo = User.builder().id(feedback.getReviewerId()).kind(UserKind.HUMAN)
                    .profile(UserProfile.builder().firstName("Bo").lastName("Berg").build()).build();
            when(sessionQueryService.findEntitiesByIds(plan.getOrganizationId(), Set.of(latestSession.getId())))
                    .thenReturn(Map.of(latestSession.getId(), latestSession));
            when(skillsUserQueryService.getHumanEntitiesByIds(Set.of(bo.getId()))).thenReturn(Map.of(bo.getId(), bo));

            // Act: the feedback is mapped for the CLI of a session.
            List<PlanFeedbackDeliveryResponse> deliveries = planMapper.toDeliveryResponses(List.of(feedback),
                    List.of(plan), List.of(version));

            // Assert: one delivery with every field, the page link without a doubled slash.
            assertEquals(1, deliveries.size());
            PlanFeedbackDeliveryResponse delivery = deliveries.getFirst();
            assertEquals(feedback.getId(), delivery.id());
            assertEquals(plan.getId(), delivery.planId());
            assertEquals("https://skills.example.com/plans/" + plan.getId(), delivery.planUrl());
            assertEquals(PlanKind.SPEC, delivery.kind());
            assertEquals(plan.getPath(), delivery.path());
            assertEquals(2, delivery.versionNumber());
            assertEquals(3, delivery.latestVersionNumber());
            assertEquals("session-1", delivery.sessionId());
            assertEquals("Bo Berg", delivery.reviewerName());
            assertEquals(PlanFeedbackDecision.REQUEST_CHANGES, delivery.decision());
            assertEquals("Split step 3", delivery.comment());
            assertEquals(3, delivery.lineStart());
            assertEquals(4, delivery.lineEnd());
            assertEquals("quoted text", delivery.quote());
            assertEquals(CREATED_AT, delivery.createdAt());
        }

        @Test
        @DisplayName("A reviewer who gave two items, and a session that receives both, are each read once")
        void oneReviewerTwice_isReadOnce() {
            // Arrange: Bo gave two items on the same plan, both waiting for its latest session.
            Plan plan = aPlan(PlanKind.SESSION, null);
            Session latestSession = aSession(plan.getUserId());
            plan.setLatestSessionId(latestSession.getId());
            PlanVersion version = aPlanVersion();
            PlanFeedback first = aDeliveredFeedback();
            first.setPlanId(plan.getId());
            first.setVersionId(version.getId());
            PlanFeedback second = aDeliveredFeedback();
            second.setPlanId(plan.getId());
            second.setVersionId(version.getId());
            second.setReviewerId(first.getReviewerId());
            User bo = User.builder().id(first.getReviewerId()).kind(UserKind.HUMAN)
                    .profile(UserProfile.builder().firstName("Bo").lastName("Berg").build()).build();
            when(sessionQueryService.findEntitiesByIds(plan.getOrganizationId(), Set.of(latestSession.getId())))
                    .thenReturn(Map.of(latestSession.getId(), latestSession));
            when(skillsUserQueryService.getHumanEntitiesByIds(Set.of(bo.getId()))).thenReturn(Map.of(bo.getId(), bo));

            // Act: both items are mapped for the CLI of the session.
            List<PlanFeedbackDeliveryResponse> deliveries = planMapper.toDeliveryResponses(List.of(first, second),
                    List.of(plan), List.of(version));

            // Assert: both items, in order, name Bo, who was read once, as was the session.
            assertEquals(first.getId(), deliveries.get(0).id());
            assertEquals(second.getId(), deliveries.get(1).id());
            assertEquals("Bo Berg", deliveries.get(0).reviewerName());
            assertEquals("Bo Berg", deliveries.get(1).reviewerName());
            verify(skillsUserQueryService).getHumanEntitiesByIds(Set.of(bo.getId()));
            verify(sessionQueryService).findEntitiesByIds(plan.getOrganizationId(), Set.of(latestSession.getId()));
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

            // Act: the verdict is mapped.
            PlanVerdictResponse verdict = planMapper.toVerdictResponse(plan);

            // Assert: every field is shown, the page link without a doubled slash.
            assertEquals(plan.getId(), verdict.planId());
            assertEquals(PlanKind.SESSION, verdict.kind());
            assertEquals("https://skills.example.com/plans/" + plan.getId(), verdict.planUrl());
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
            // Arrange: the latest version of an agent plan of a ticket, which the ticket app still names.
            UUID ticketId = UUID.randomUUID();
            Plan plan = aPlan(PlanKind.AGENT, ticketId);
            PlanVersion version = aPlanVersion();
            version.setNumber(plan.getLatestVersionNumber());
            when(agentTicketReader.findAllByIds(plan.getOrganizationId(), List.of(ticketId)))
                    .thenReturn(Map.of(ticketId, aTicket(ticketId, UUID.randomUUID())));
            // The repository domain names the plan's repository as GitHub does.
            when(repositoryQueryService.getOwnerAndName(plan.getOrganizationId(), plan.getRepositoryId()))
                    .thenReturn("korurlabs/loop-it");

            // Act: the version is mapped for the reviewer agent.
            AgentPlanReviewResponse review = planMapper.toAgentPlanReviewResponse(plan, version);

            // Assert: every field is shown, with the ticket's key, title and description and the repository's name.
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
            when(agentTicketReader.findAllByIds(plan.getOrganizationId(), List.of(plan.getTicketId())))
                    .thenReturn(Map.of());

            // Act: the version is mapped for the reviewer agent.
            AgentPlanReviewResponse review = planMapper.toAgentPlanReviewResponse(plan, aPlanVersion());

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
            PlanFeedbackRequest feedback = planMapper.toFeedbackRequest(request, aPlanVersion());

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
            PlanFeedbackRequest feedback = planMapper.toFeedbackRequest(request, aPlanVersion());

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
            PlanFeedbackRequest feedback = planMapper.toFeedbackRequest(request, aPlanVersion());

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
