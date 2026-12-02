package com.korur.oba.apps.kaya.agentwork.helper;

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
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.kaya.plan.entity.Plan;
import com.korur.oba.apps.kaya.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.kaya.plan.dto.response.embedded.PlanReferenceResponse;
import com.korur.oba.apps.kaya.plan.entity.PlanVersion;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.kaya.plan.enums.PlanReviewState;
import com.korur.oba.apps.kaya.plan.service.PlanQueryService;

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
                new PlanReferenceResponse(UUID.randomUUID(), "Ada Lovelace"), kind, comment, 3, 4, "step 2",
                Instant.parse("2026-11-30T10:00:00Z"), null, null);
    }

    private void givenPlan(int latest, PlanReviewState reviewState) {
        Plan plan = Plan.builder().id(planId).latestVersionNumber(latest).reviewState(reviewState).build();
        when(planQueryService.findAgentPlan(organizationId, ticketId)).thenReturn(Optional.of(plan));
    }

    @Test
    void listOfTicket_noRows_returnsEmpty() {
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId)).thenReturn(List.of());

        assertTrue(reader.listOfTicket(ticketId).isEmpty());
    }

    @Test
    void listOfTicket_noKayaPlan_returnsEmpty() {
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, UUID.randomUUID())));
        when(planQueryService.findAgentPlan(organizationId, ticketId)).thenReturn(Optional.empty());

        assertTrue(reader.listOfTicket(ticketId).isEmpty());
    }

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

    @Test
    void listOfTicket_rowWithoutKayaVersion_isSkipped() {
        UUID v1 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1), row(2, UUID.randomUUID())));
        givenPlan(2, PlanReviewState.OPEN);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getFeedback(planId)).thenReturn(List.of());

        assertEquals(1, reader.listOfTicket(ticketId).size());
    }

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

    @Test
    void find_unknownRow_returnsEmpty() {
        UUID id = UUID.randomUUID();
        when(agentPlanVersionRepository.findById(id)).thenReturn(Optional.empty());

        assertTrue(reader.find(id).isEmpty());
    }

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

    @Test
    void findLatest_noRows_returnsEmpty() {
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId)).thenReturn(List.of());

        assertTrue(reader.findLatest(ticketId).isEmpty());
    }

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
