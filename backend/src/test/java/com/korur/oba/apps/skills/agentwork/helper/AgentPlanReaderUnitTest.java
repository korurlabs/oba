package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.skills.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.skills.plan.entity.PlanVersion;
import com.korur.oba.apps.skills.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;
import com.korur.oba.apps.skills.plan.service.PlanQueryService;

@ExtendWith(MockitoExtension.class)
class AgentPlanReaderUnitTest {

    @Mock
    private AgentPlanVersionRepository agentPlanVersionRepository;
    @Mock
    private PlanQueryService planQueryService;

    private AgentPlanReader reader;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID planId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        reader = new AgentPlanReader(agentPlanVersionRepository, planQueryService);
    }

    private AgentPlanVersion row(int number, UUID planVersionId) {
        return AgentPlanVersion.builder().id(UUID.randomUUID()).organizationId(organizationId).ticketId(ticketId)
                .planId(planId).planVersionId(planVersionId).versionNumber(number).build();
    }

    private PlanVersion version(UUID id, int number) {
        return PlanVersion.builder().id(id).planId(planId).number(number).content("plan " + number)
                .contentSha256("sha" + number).build();
    }

    private PlanFeedbackResponse feedback(int versionNumber, PlanFeedbackDecision kind, String comment) {
        return new PlanFeedbackResponse(UUID.randomUUID(), versionNumber,
                new PlanReferenceResponse(UUID.randomUUID(), "Ada Lovelace", null), kind, comment, 3, 4, "step 2",
                Instant.parse("2026-11-30T10:00:00Z"), null, null);
    }

    private void givenPlan(int latest, PlanReviewState reviewState) {
        Plan plan = Plan.builder().id(planId).latestVersionNumber(latest).reviewState(reviewState).build();
        when(planQueryService.findAgentPlan(organizationId, ticketId)).thenReturn(Optional.of(plan));
    }

    /**
     * A ticket without any stored plan version reads as an empty list, since no run of the ticket has submitted a plan
     * yet.
     */
    @Test
    void listOfTicket_noRows_returnsEmpty() {
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId)).thenReturn(List.of());

        assertTrue(reader.listOfTicket(ticketId).isEmpty());
    }

    /**
     * A ticket that has a stored plan version row but no AGENT plan in Skills reads as an empty list.
     */
    @Test
    void listOfTicket_noSkillsPlan_returnsEmpty() {
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, UUID.randomUUID())));
        when(planQueryService.findAgentPlan(organizationId, ticketId)).thenReturn(Optional.empty());

        assertTrue(reader.listOfTicket(ticketId).isEmpty());
    }

    /**
     * The only version of a plan nobody has decided on carries the plan's OPEN review state, its content and its
     * content digest, with no decision and no feedback.
     */
    @Test
    void listOfTicket_latestWithoutDecision_carriesTheOpenReviewState() {
        UUID v1 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1)));
        givenPlan(1, PlanReviewState.OPEN);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getFeedback(planId)).thenReturn(List.of());

        List<AgentPlanVersionView> views = reader.listOfTicket(ticketId);

        assertEquals(1, views.size());
        assertEquals(PlanReviewState.OPEN, views.get(0).reviewState());
        assertEquals("plan 1", views.get(0).content());
        assertEquals("sha1", views.get(0).contentSha256());
        assertNull(views.get(0).decision());
        assertTrue(views.get(0).feedback().isEmpty());
    }

    /**
     * Of three versions, only the newest carries the plan's APPROVED review state, because a decision is given only on
     * the newest version. Each version keeps its own feedback and decision: the first its request for changes, the
     * second none and the third its approval.
     */
    @Test
    void listOfTicket_threeVersions_onlyTheNewestCarriesThePlanReviewState() {
        UUID v1 = UUID.randomUUID();
        UUID v2 = UUID.randomUUID();
        UUID v3 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1), row(2, v2), row(3, v3)));
        givenPlan(3, PlanReviewState.APPROVED);
        when(planQueryService.getVersionEntities(planId))
                .thenReturn(List.of(version(v1, 1), version(v2, 2), version(v3, 3)));
        PlanFeedbackResponse rejected = feedback(1, PlanFeedbackDecision.REQUEST_CHANGES, "narrow the scope");
        PlanFeedbackResponse approved = feedback(3, PlanFeedbackDecision.APPROVE, null);
        when(planQueryService.getFeedback(planId)).thenReturn(List.of(rejected, approved));

        List<AgentPlanVersionView> views = reader.listOfTicket(ticketId);

        assertNull(views.get(0).reviewState());
        assertEquals(rejected, views.get(0).decision());
        assertNull(views.get(1).reviewState());
        assertNull(views.get(1).decision());
        assertEquals(PlanReviewState.APPROVED, views.get(2).reviewState());
        assertEquals(approved, views.get(2).decision());
        assertEquals(List.of(rejected), views.get(0).feedback());
        assertTrue(views.get(1).feedback().isEmpty());
        assertEquals(List.of(approved), views.get(2).feedback());
    }

    /**
     * A version with a comment before and after a request for changes keeps all three as its feedback, oldest first,
     * and takes the request for changes as its decision, because a comment decides nothing.
     */
    @Test
    void listOfTicket_commentsAndADecision_keepsAllFeedbackAndTheDecisionIsTheDecidingOne() {
        UUID v1 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1)));
        givenPlan(1, PlanReviewState.CHANGES_REQUESTED);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        PlanFeedbackResponse lineComment = feedback(1, PlanFeedbackDecision.COMMENT, "rename this");
        PlanFeedbackResponse sentBack = feedback(1, PlanFeedbackDecision.REQUEST_CHANGES, "no");
        PlanFeedbackResponse lateComment = feedback(1, PlanFeedbackDecision.COMMENT, "and add a test");
        when(planQueryService.getFeedback(planId)).thenReturn(List.of(lineComment, sentBack, lateComment));

        AgentPlanVersionView view = reader.listOfTicket(ticketId).get(0);

        assertEquals(PlanReviewState.CHANGES_REQUESTED, view.reviewState());
        assertEquals(sentBack, view.decision());
        assertEquals(List.of(lineComment, sentBack, lateComment), view.feedback());
    }

    /**
     * A stored row whose plan version Skills does not hold is left out, so the list holds only the one version Skills has.
     */
    @Test
    void listOfTicket_rowWithoutSkillsVersion_isSkipped() {
        UUID v1 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1), row(2, UUID.randomUUID())));
        givenPlan(2, PlanReviewState.OPEN);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getFeedback(planId)).thenReturn(List.of());

        assertEquals(1, reader.listOfTicket(ticketId).size());
    }

    /**
     * Finding a stored row by its id returns the view of that row's version.
     */
    @Test
    void find_knownRow_returnsItsView() {
        UUID v1 = UUID.randomUUID();
        AgentPlanVersion row = row(1, v1);
        when(agentPlanVersionRepository.findById(row.getId())).thenReturn(Optional.of(row));
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId)).thenReturn(List.of(row));
        givenPlan(1, PlanReviewState.OPEN);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getFeedback(planId)).thenReturn(List.of());

        assertEquals(row.getId(), reader.find(row.getId()).orElseThrow().row().getId());
    }

    /**
     * Finding an id that no stored row has returns empty.
     */
    @Test
    void find_unknownRow_returnsEmpty() {
        UUID id = UUID.randomUUID();
        when(agentPlanVersionRepository.findById(id)).thenReturn(Optional.empty());

        assertTrue(reader.find(id).isEmpty());
    }

    /**
     * The newest version of a plan that is still OPEN is not found as approved.
     */
    @Test
    void findApproved_proposedVersion_returnsEmpty() {
        UUID v1 = UUID.randomUUID();
        AgentPlanVersion row = row(1, v1);
        when(agentPlanVersionRepository.findById(row.getId())).thenReturn(Optional.of(row));
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId)).thenReturn(List.of(row));
        givenPlan(1, PlanReviewState.OPEN);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getFeedback(planId)).thenReturn(List.of());

        assertTrue(reader.findApproved(row.getId()).isEmpty());
    }

    /**
     * The newest version of an APPROVED plan is found as approved.
     */
    @Test
    void findApproved_approvedVersion_returnsIt() {
        UUID v1 = UUID.randomUUID();
        AgentPlanVersion row = row(1, v1);
        when(agentPlanVersionRepository.findById(row.getId())).thenReturn(Optional.of(row));
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId)).thenReturn(List.of(row));
        givenPlan(1, PlanReviewState.APPROVED);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getFeedback(planId))
                .thenReturn(List.of(feedback(1, PlanFeedbackDecision.APPROVE, null)));

        assertTrue(reader.findApproved(row.getId()).isPresent());
    }

    /**
     * Of two versions, the newest (version 2) is returned as the latest.
     */
    @Test
    void findLatest_twoVersions_returnsTheNewest() {
        UUID v1 = UUID.randomUUID();
        UUID v2 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1), row(2, v2)));
        givenPlan(2, PlanReviewState.OPEN);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1), version(v2, 2)));
        when(planQueryService.getFeedback(planId)).thenReturn(List.of());

        assertEquals("plan 2", reader.findLatest(ticketId).orElseThrow().content());
    }

    /**
     * A ticket without stored plan versions has no latest version.
     */
    @Test
    void findLatest_noRows_returnsEmpty() {
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId)).thenReturn(List.of());

        assertTrue(reader.findLatest(ticketId).isEmpty());
    }

    /**
     * A ticket whose newest plan version belongs to an APPROVED plan has an approved plan.
     */
    @Test
    void hasApproved_latestApproved_returnsTrue() {
        UUID v1 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1)));
        givenPlan(1, PlanReviewState.APPROVED);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getFeedback(planId))
                .thenReturn(List.of(feedback(1, PlanFeedbackDecision.APPROVE, null)));

        assertTrue(reader.hasApproved(ticketId));
    }

    /**
     * A ticket whose newest plan version is still OPEN, without feedback, has no approved plan.
     */
    @Test
    void hasApproved_latestProposed_returnsFalse() {
        UUID v1 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1)));
        givenPlan(1, PlanReviewState.OPEN);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getFeedback(planId)).thenReturn(List.of());

        assertFalse(reader.hasApproved(ticketId));
    }

    /**
     * Versions 1 and 2 were sent back with a request for changes, and version 2 also got a comment, so 2 versions count
     * as rejected: the comment and the undecided version 3 do not count.
     */
    @Test
    void countRejected_twoSentBack_returnsTwo() {
        UUID v1 = UUID.randomUUID();
        UUID v2 = UUID.randomUUID();
        UUID v3 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1), row(2, v2), row(3, v3)));
        givenPlan(3, PlanReviewState.OPEN);
        when(planQueryService.getVersionEntities(planId))
                .thenReturn(List.of(version(v1, 1), version(v2, 2), version(v3, 3)));
        when(planQueryService.getFeedback(planId)).thenReturn(List.of(
                feedback(1, PlanFeedbackDecision.REQUEST_CHANGES, "a"),
                feedback(2, PlanFeedbackDecision.COMMENT, "c"),
                feedback(2, PlanFeedbackDecision.REQUEST_CHANGES, "b")));

        assertEquals(2L, reader.countRejected(ticketId));
    }
}
