package com.korur.oba.apps.kaya.plan.service.impl;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mapstruct.factory.Mappers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.delivery.DeliveryProposalProperties;
import com.korur.oba.apps.kaya.identity.helper.UserAccessHelper;
import com.korur.oba.apps.kaya.identity.service.KayaUserQueryService;
import com.korur.oba.apps.kaya.identity.service.OrganizationAccessQueryService;
import com.korur.oba.apps.kaya.machine.dto.MachinePrincipal;
import com.korur.oba.apps.kaya.pack.service.PackQueryService;
import com.korur.oba.apps.kaya.plan.dto.response.PlanVerdictResponse;
import com.korur.oba.apps.kaya.plan.entity.Plan;
import com.korur.oba.apps.kaya.plan.enums.PlanKind;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.apps.kaya.plan.mapper.PlanMapper;
import com.korur.oba.apps.kaya.plan.repository.PlanFeedbackRepository;
import com.korur.oba.apps.kaya.plan.repository.PlanRepository;
import com.korur.oba.apps.kaya.plan.repository.PlanVersionRepository;
import com.korur.oba.apps.kaya.repository.service.RepositoryQueryService;
import com.korur.oba.apps.kaya.session.entity.Session;
import com.korur.oba.apps.kaya.session.service.SessionQueryService;
import com.korur.oba.dojo.dto.SortResolver;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * The plans a session's terminal waits on, read through {@link PlanQueryServiceImpl}.
 */
@ExtendWith(MockitoExtension.class)
class PlanQueryServiceImplUnitTest {

    private static final String SESSION_ID = "session-1";

    @Mock
    private PlanRepository planRepository;
    @Mock
    private PlanVersionRepository planVersionRepository;
    @Mock
    private PlanFeedbackRepository planFeedbackRepository;
    @Mock
    private SessionQueryService sessionQueryService;
    @Mock
    private KayaUserQueryService kayaUserQueryService;
    @Mock
    private RepositoryQueryService repositoryQueryService;
    @Mock
    private PackQueryService packQueryService;
    @Mock
    private OrganizationAccessQueryService organizationAccessQueryService;
    @Mock
    private UserAccessHelper userAccessHelper;

    private PlanQueryServiceImpl planQueryService;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID machineUserId = UUID.randomUUID();
    private final MachinePrincipal machine = new MachinePrincipal(organizationId, machineUserId, UUID.randomUUID(),
            UUID.randomUUID(), "laptop");

    @BeforeEach
    void setUp() {
        // The web app's address ends in a slash, which the plan page must not double.
        planQueryService = new PlanQueryServiceImpl(planRepository, planVersionRepository, planFeedbackRepository,
                sessionQueryService, kayaUserQueryService, repositoryQueryService, packQueryService,
                organizationAccessQueryService, userAccessHelper, new DeliveryProposalProperties("https://kaya.example.com/"),
                Mappers.getMapper(PlanMapper.class), new LoggingService(), new SortResolver(new LoggingService()));
    }

    /** A plan of the machine's user in the given state. */
    private Plan aPlanIn(PlanReviewState state) {
        return Plan.builder().id(UUID.randomUUID()).organizationId(organizationId).kind(PlanKind.SESSION)
                .title("Add the plan gate").userId(machineUserId).reviewState(state).latestVersionNumber(1).build();
    }

    /**
     * Kaya received the session from the machine's organization, and the session wrote the latest version of
     * these plans, given in the repository's order: the plan changed last first.
     */
    private void theReceivedSessionWroteLast(Plan... plansChangedLastFirst) {
        Session session = Session.builder().id(UUID.randomUUID()).organizationId(organizationId).sessionId(SESSION_ID)
                .userId(machineUserId).build();
        when(sessionQueryService.findEntityBySessionId(organizationId, SESSION_ID)).thenReturn(Optional.of(session));
        when(planRepository.findWrittenLastBySession(organizationId, machineUserId, session.getId(), PlanKind.AGENT))
                .thenReturn(List.of(plansChangedLastFirst));
    }

    @Nested
    @DisplayName("Reading the plans a session's terminal waits on")
    class GetSessionPlans {

        @Test
        @DisplayName("A session Kaya has not received yet has written no plan, so no plan is read")
        void sessionNotReceivedYet_returnsNoPlanAndReadsNone() {
            // Arrange
            // The CLI asks before the session's first batch reached Kaya.
            when(sessionQueryService.findEntityBySessionId(organizationId, SESSION_ID)).thenReturn(Optional.empty());

            // Act: the terminal asks for its plans.
            List<PlanVerdictResponse> verdicts = planQueryService.getSessionPlans(machine, SESSION_ID);

            // Assert: the answer is empty, and no plan was looked up.
            assertTrue(verdicts.isEmpty());
            verifyNoInteractions(planRepository);
        }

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
            List<PlanVerdictResponse> verdicts = planQueryService.getSessionPlans(machine, SESSION_ID);

            // Assert: the plan changed last and both open plans, in that order; the older plan sent back is left out.
            assertEquals(3, verdicts.size());
            assertEquals(List.of(approvedLast.getId(), openSecond.getId(), openFourth.getId()),
                    List.of(verdicts.get(0).planId(), verdicts.get(1).planId(), verdicts.get(2).planId()));
        }

        @Test
        @DisplayName("Each plan comes with its page in the web app, its latest version and its review state")
        void plan_isDescribedWithItsPageVersionAndState() {
            // Arrange
            // The session wrote version 3 of one open plan.
            Plan plan = aPlanIn(PlanReviewState.OPEN);
            plan.setLatestVersionNumber(3);
            theReceivedSessionWroteLast(plan);

            // Act: the terminal asks for its plans.
            List<PlanVerdictResponse> verdicts = planQueryService.getSessionPlans(machine, SESSION_ID);

            // Assert: the plan comes with its kind, version and state, and its page has a single slash after the address.
            assertEquals(List.of(new PlanVerdictResponse(plan.getId(), PlanKind.SESSION,
                    "https://kaya.example.com/plans/" + plan.getId(), 3, PlanReviewState.OPEN)), verdicts);
        }
    }
}
