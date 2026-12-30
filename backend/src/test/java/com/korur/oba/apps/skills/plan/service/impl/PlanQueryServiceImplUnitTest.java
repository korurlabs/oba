package com.korur.oba.apps.skills.plan.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Sort;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.dto.response.AgentChatInputRef;
import com.korur.oba.apps.skills.agentwork.service.AgentChatInputQueryService;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewFolderValidator;
import com.korur.oba.apps.skills.agentwork.validator.AgentReviewValidator;
import com.korur.oba.apps.skills.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.skills.identity.helper.UserAccessHelper;
import com.korur.oba.apps.skills.identity.mock_data.IdentityMocks;
import com.korur.oba.apps.skills.identity.service.SkillsUserQueryService;
import com.korur.oba.apps.skills.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.skills.machine.dto.MachinePrincipal;
import com.korur.oba.apps.skills.pack.service.PackQueryService;
import com.korur.oba.apps.skills.plan.dto.request.PlanSessionPlansQueryRequest;
import com.korur.oba.apps.skills.plan.dto.response.PlanDetailResponse;
import com.korur.oba.apps.skills.plan.dto.response.PlanVerdictResponse;
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.enums.PlanKind;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;
import com.korur.oba.apps.skills.plan.mapper.PlanMapper;
import com.korur.oba.apps.skills.plan.repository.PlanFeedbackRepository;
import com.korur.oba.apps.skills.plan.repository.PlanRepository;
import com.korur.oba.apps.skills.plan.repository.PlanVersionRepository;
import com.korur.oba.apps.skills.plan.validator.PlanValidator;
import com.korur.oba.apps.skills.repository.enums.RepositoryStatus;
import com.korur.oba.apps.skills.repository.mock_data.RepositoryMocks;
import com.korur.oba.apps.skills.repository.service.RepositoryQueryService;
import com.korur.oba.apps.skills.session.dto.internal.SessionReaderInternal;
import com.korur.oba.apps.skills.session.entity.Session;
import com.korur.oba.apps.skills.session.service.SessionQueryService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.service.AgentTicketReader;
import com.korur.oba.shrine.identity.entity.User;

/**
 * The plans a session's terminal waits on, and the page of one plan, read through {@link PlanQueryServiceImpl}.
 */
@ExtendWith(MockitoExtension.class)
class PlanQueryServiceImplUnitTest {

    private static final String SESSION_ID = "session-1";
    /** The one order of a session's plans: the plan changed last first, then the id descending. */
    private static final Sort PLANS_CHANGED_LAST_FIRST = Sort.by(Sort.Direction.DESC, "lastChangedAt")
            .and(Sort.by(Sort.Direction.DESC, "id"));

    @Mock
    private PlanRepository planRepository;
    @Mock
    private PlanVersionRepository planVersionRepository;
    @Mock
    private PlanFeedbackRepository planFeedbackRepository;
    @Mock
    private SessionQueryService sessionQueryService;
    @Mock
    private SkillsUserQueryService skillsUserQueryService;
    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private PackQueryService packQueryService;
    @Mock
    private OrganizationAccessQueryService organizationAccessQueryService;
    @Mock
    private UserAccessHelper userAccessHelper;
    @Mock
    private AgentTicketReader agentTicketReader;
    @Mock
    private AgentChatInputQueryService agentChatInputQueryService;

    private PlanQueryServiceImpl planQueryService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID machineUserId = UUID.randomUUID();
    private final MachinePrincipal machine = new MachinePrincipal(organizationId, machineUserId, UUID.randomUUID(),
            UUID.randomUUID(), "laptop");

    @BeforeEach
    void setUp() {
        // The web app's address ends in a slash, which the plan page must not double.
        planQueryService = new PlanQueryServiceImpl(planRepository, planVersionRepository, planFeedbackRepository,
                sessionQueryService, skillsUserQueryService, repositoryQueryService,
                organizationAccessQueryService, userAccessHelper, new DeliveryProposalProperties("https://skills.example.com/"),
                new PlanMapper(repositoryQueryService, packQueryService, skillsUserQueryService, agentTicketReader,
                        agentChatInputQueryService, sessionQueryService, new DeliveryProposalProperties("https://skills.example.com/")),
                new LoggingService(), new SortResolver(new LoggingService()),
                new PlanValidator(planVersionRepository, new LoggingService()), mock(AgentReviewValidator.class),
                mock(AgentReviewFolderValidator.class));
    }

    /** The terminal's question for the plans of its session, without a sort of its own, as the CLI sends it. */
    private PlanSessionPlansQueryRequest aQueryForTheSession() {
        PlanSessionPlansQueryRequest query = new PlanSessionPlansQueryRequest();
        query.setSessionId(SESSION_ID);
        return query;
    }

    /** A plan of the machine's user in the given state. */
    private Plan aPlanIn(PlanReviewState state) {
        return Plan.builder().id(UUID.randomUUID()).organizationId(organizationId).kind(PlanKind.SESSION)
                .title("Add the plan gate").userId(machineUserId).reviewState(state).latestVersionNumber(1).build();
    }

    /**
     * Skills received the session from the machine's organization, and the session wrote the latest version of
     * these plans, given by the repository in the one order of a session's plans: the plan changed last first.
     * Answers the received session.
     */
    private Session theReceivedSessionWroteLast(Plan... plansChangedLastFirst) {
        Session session = Session.builder().id(UUID.randomUUID()).organizationId(organizationId).sessionId(SESSION_ID)
                .userId(machineUserId).build();
        when(sessionQueryService.findEntityBySessionId(organizationId, SESSION_ID)).thenReturn(Optional.of(session));
        when(planRepository.findWrittenLastBySession(organizationId, machineUserId, session.getId(), PlanKind.AGENT,
                PLANS_CHANGED_LAST_FIRST)).thenReturn(List.of(plansChangedLastFirst));
        return session;
    }

    @Nested
    @DisplayName("Reading the plans a session's terminal waits on")
    class GetSessionPlans {

        /**
         * The terminal asks for its plans before Skills received the session: the answer is empty and the plan
         * repository is never read.
         */
        @Test
        @DisplayName("A session Skills has not received yet has written no plan, so no plan is read")
        void sessionNotReceivedYet_returnsNoPlanAndReadsNone() {
            // Arrange
            // The CLI asks before the session's first batch reached Skills.
            when(sessionQueryService.findEntityBySessionId(organizationId, SESSION_ID)).thenReturn(Optional.empty());

            // Act: the terminal asks for its plans.
            List<PlanVerdictResponse> verdicts = planQueryService.getSessionPlans(machine, aQueryForTheSession());

            // Assert: the answer is empty, and no plan was looked up.
            assertTrue(verdicts.isEmpty());
            verifyNoInteractions(planRepository);
        }

        /**
         * The session wrote four plans, changed last first an approved, an open, a sent-back and an open plan: the
         * answer holds the approved plan changed last and both open plans, in the repository's order, and leaves out
         * the older plan sent back.
         */
        @Test
        @DisplayName("The session sees every plan still open and the verdict of the plan it changed last")
        void decidedAndOpenPlans_keepEveryOpenPlanAndTheLastChangedOneInOrder() {
            // Arrange
            // Changed last first: an approved plan, an open plan, a plan sent back, and another open plan.
            Plan approvedLast = aPlanIn(PlanReviewState.APPROVED);
            Plan openSecond = aPlanIn(PlanReviewState.OPEN);
            Plan sentBackThird = aPlanIn(PlanReviewState.CHANGES_REQUESTED);
            Plan openFourth = aPlanIn(PlanReviewState.OPEN);
            theReceivedSessionWroteLast(approvedLast, openSecond, sentBackThird, openFourth);

            // Act: the terminal asks for its plans.
            List<PlanVerdictResponse> verdicts = planQueryService.getSessionPlans(machine, aQueryForTheSession());

            // Assert: the plan changed last and both open plans, in that order; the older plan sent back is left out.
            assertEquals(3, verdicts.size());
            assertEquals(List.of(approvedLast.getId(), openSecond.getId(), openFourth.getId()),
                    List.of(verdicts.get(0).planId(), verdicts.get(1).planId(), verdicts.get(2).planId()));
        }

        /**
         * The session wrote version 3 of one open plan: the answer describes it with its kind, its page in the web app
         * (one slash after the configured address that ends in a slash), version 3 and its open state.
         */
        @Test
        @DisplayName("Each plan comes with its page in the web app, its latest version and its review state")
        void plan_isDescribedWithItsPageVersionAndState() {
            // Arrange
            // The session wrote version 3 of one open plan.
            Plan plan = aPlanIn(PlanReviewState.OPEN);
            plan.setLatestVersionNumber(3);
            theReceivedSessionWroteLast(plan);

            // Act: the terminal asks for its plans.
            List<PlanVerdictResponse> verdicts = planQueryService.getSessionPlans(machine, aQueryForTheSession());

            // Assert: the plan comes with its kind, version and state, and its page has a single slash after the address.
            assertEquals(List.of(new PlanVerdictResponse(plan.getId(), PlanKind.SESSION,
                    "https://skills.example.com/plans/" + plan.getId(), 3, PlanReviewState.OPEN)), verdicts);
        }

        /**
         * The terminal asks for its plans sorted by title, ascending: the sort is ignored and the plans are still
         * read changed last first, so the plan whose verdict the session shows stays the plan changed last.
         */
        @Test
        @DisplayName("A sort the terminal asks for is ignored: the plans are always read changed last first")
        void requestedSort_isIgnoredAndThePlansAreReadChangedLastFirst() {
            // Arrange
            // The session wrote one open plan, and the terminal asks for the plans sorted by title.
            Plan plan = aPlanIn(PlanReviewState.OPEN);
            Session session = theReceivedSessionWroteLast(plan);
            PlanSessionPlansQueryRequest sortedByTitle = aQueryForTheSession();
            sortedByTitle.setSortBy("title");
            sortedByTitle.setSortDirection("asc");

            // Act: the terminal asks for its plans.
            List<PlanVerdictResponse> verdicts = planQueryService.getSessionPlans(machine, sortedByTitle);

            // Assert: the plan comes back, read in the one order of a session's plans, not by title.
            assertEquals(1, verdicts.size());
            assertEquals(plan.getId(), verdicts.get(0).planId());
            verify(planRepository).findWrittenLastBySession(organizationId, machineUserId, session.getId(),
                    PlanKind.AGENT, PLANS_CHANGED_LAST_FIRST);
        }
    }

    /**
     * The page of one plan: an agent plan names the ticket it was written for, so the page links to the ticket's
     * runs.
     */
    @Nested
    @DisplayName("Reading the page of one plan")
    class GetPlan {

        private final User reader = IdentityMocks.user("ada@example.com");
        private final UUID repositoryId = UUID.randomUUID();

        /** A plan of the given kind in a repository of the organization, found by its id. */
        private Plan aStoredPlan(PlanKind kind, UUID userId, UUID ticketId) {
            Plan plan = Plan.builder().id(UUID.randomUUID()).organizationId(organizationId).repositoryId(repositoryId)
                    .kind(kind).title("Change the lookup").userId(userId).ticketId(ticketId)
                    .reviewState(PlanReviewState.APPROVED).latestVersionNumber(1).build();
            when(planRepository.findByIdAndOrganizationId(plan.getId(), organizationId)).thenReturn(Optional.of(plan));
            when(repositoryQueryService.getEntityById(organizationId, repositoryId))
                    .thenReturn(RepositoryMocks.repository(organizationId, "git@example:village.git",
                            RepositoryStatus.ACTIVE));
            // The reader is an ADMIN, who reads every session of the plan.
            when(sessionQueryService.getReader(reader, organizationId))
                    .thenReturn(new SessionReaderInternal(true, Set.of(reader.getId())));
            return plan;
        }

        /**
         * An agent plan names its ticket by key and board, read through the ticket reader that also names a ticket
         * deleted since.
         */
        @Test
        @DisplayName("An agent plan names its ticket by key and board")
        void agentPlan_namesItsTicketByKeyAndBoard() {
            // Arrange: an approved agent plan written for ticket KZN-311 on a board.
            UUID ticketId = UUID.randomUUID();
            UUID boardId = UUID.randomUUID();
            Plan plan = aStoredPlan(PlanKind.AGENT, UUID.randomUUID(), ticketId);
            when(agentTicketReader.findAllByIds(organizationId, List.of(ticketId)))
                    .thenReturn(Map.of(ticketId, new AgentTicketView(ticketId, "KZN-311", "Title", null,
                            AgentTicketStage.IN_PROGRESS, false, boardId, organizationId, false)));

            // Act: the reader opens the plan's page.
            PlanDetailResponse page = planQueryService.getPlan(reader, organizationId, plan.getId());

            // Assert: the page names the ticket by key and board.
            assertEquals("KZN-311", page.ticketKey());
            assertEquals(boardId, page.ticketBoardId());
        }

        /**
         * A spec plan has no ticket, so its page names none and the ticket reader is never asked.
         */
        @Test
        @DisplayName("A spec plan names no ticket and never asks for one")
        void specPlan_namesNoTicketAndNeverAsksForOne() {
            // Arrange: the reader's own spec plan, written for no ticket.
            Plan plan = aStoredPlan(PlanKind.SPEC, reader.getId(), null);

            // Act: the reader opens the plan's page.
            PlanDetailResponse page = planQueryService.getPlan(reader, organizationId, plan.getId());

            // Assert: no ticket is named and the ticket reader was not asked.
            assertNull(page.ticketKey());
            assertNull(page.ticketBoardId());
            verifyNoInteractions(agentTicketReader);
        }

        /**
         * The people who decide an agent plan see what people asked of its agent about the ticket, the same inputs
         * the ticket's next plan run reads, in the order the read gives them.
         */
        @Test
        @DisplayName("An agent plan shows what people asked of its agent about the ticket")
        void agentPlan_showsTheChatInputsOfItsTicket() {
            // Arrange: an agent plan whose ticket holds two inputs, oldest first.
            UUID ticketId = UUID.randomUUID();
            Plan plan = aStoredPlan(PlanKind.AGENT, UUID.randomUUID(), ticketId);
            List<AgentChatInputRef> inputs = List.of(
                    new AgentChatInputRef("Ada Lovelace", "Use the existing helper.", Instant.parse("2026-12-09T09:00:00Z")),
                    new AgentChatInputRef("Alan Turing", "Split the change.", Instant.parse("2026-12-09T10:00:00Z")));
            when(agentChatInputQueryService.findNewestChatInputs(organizationId, ticketId)).thenReturn(inputs);

            // Act: the reader opens the plan's page.
            PlanDetailResponse page = planQueryService.getPlan(reader, organizationId, plan.getId());

            // Assert: the page shows both inputs with author, text and time, oldest first.
            assertEquals(inputs, page.chatInputs());
        }

        /**
         * A spec plan has no ticket, so its page shows no chat input and the inputs are never read.
         */
        @Test
        @DisplayName("A spec plan shows no chat input and never reads one")
        void specPlan_showsNoChatInputAndNeverReadsOne() {
            // Arrange: the reader's own spec plan, written for no ticket.
            Plan plan = aStoredPlan(PlanKind.SPEC, reader.getId(), null);

            // Act: the reader opens the plan's page.
            PlanDetailResponse page = planQueryService.getPlan(reader, organizationId, plan.getId());

            // Assert: the page shows no input and the inputs were not read.
            assertTrue(page.chatInputs().isEmpty());
            verifyNoInteractions(agentChatInputQueryService);
        }
    }
}
