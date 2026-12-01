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
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPlanState;
import com.korur.oba.apps.kaya.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.kaya.plan.entity.Plan;
import com.korur.oba.apps.kaya.plan.entity.PlanFeedback;
import com.korur.oba.apps.kaya.plan.entity.PlanVersion;
import com.korur.oba.apps.kaya.plan.enums.PlanFeedbackDecision;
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

    private PlanFeedback decision(UUID versionId, PlanFeedbackDecision kind, String comment) {
        return PlanFeedback.builder().id(UUID.randomUUID()).planId(planId).versionId(versionId)
                .reviewerId(UUID.randomUUID()).decision(kind).comment(comment).build();
    }

    private void givenPlanWithLatest(int latest) {
        Plan plan = Plan.builder().id(planId).latestVersionNumber(latest).build();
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
    void listOfTicket_latestWithoutDecision_isProposed() {
        UUID v1 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1)));
        givenPlanWithLatest(1);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getDecisionsByVersionId(planId)).thenReturn(Map.of());

        List<AgentPlanVersionView> views = reader.listOfTicket(ticketId);

        assertEquals(1, views.size());
        assertEquals(AgentPlanState.PROPOSED, views.get(0).state());
        assertEquals("plan 1", views.get(0).content());
        assertEquals("sha1", views.get(0).contentSha256());
        assertNull(views.get(0).decidedByUserId());
        assertNull(views.get(0).decisionComment());
    }

    @Test
    void listOfTicket_rejectedThenApprovedLatest_statesFollowTheDecisions() {
        UUID v1 = UUID.randomUUID();
        UUID v2 = UUID.randomUUID();
        UUID v3 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1), row(2, v2), row(3, v3)));
        givenPlanWithLatest(3);
        when(planQueryService.getVersionEntities(planId))
                .thenReturn(List.of(version(v1, 1), version(v2, 2), version(v3, 3)));
        PlanFeedback rejected = decision(v1, PlanFeedbackDecision.REQUEST_CHANGES, "narrow the scope");
        PlanFeedback approved = decision(v3, PlanFeedbackDecision.APPROVE, null);
        when(planQueryService.getDecisionsByVersionId(planId)).thenReturn(Map.of(v1, rejected, v3, approved));

        List<AgentPlanVersionView> views = reader.listOfTicket(ticketId);

        assertEquals(AgentPlanState.REJECTED, views.get(0).state());
        assertEquals("narrow the scope", views.get(0).decisionComment());
        assertEquals(rejected.getReviewerId(), views.get(0).decidedByUserId());
        assertEquals(AgentPlanState.SUPERSEDED, views.get(1).state());
        assertEquals(AgentPlanState.APPROVED, views.get(2).state());
    }

    @Test
    void listOfTicket_latestRejected_staysRejected() {
        UUID v1 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1)));
        givenPlanWithLatest(1);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getDecisionsByVersionId(planId))
                .thenReturn(Map.of(v1, decision(v1, PlanFeedbackDecision.REQUEST_CHANGES, "no")));

        assertEquals(AgentPlanState.REJECTED, reader.listOfTicket(ticketId).get(0).state());
    }

    @Test
    void listOfTicket_rowWithoutKayaVersion_isSkipped() {
        UUID v1 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1), row(2, UUID.randomUUID())));
        givenPlanWithLatest(2);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getDecisionsByVersionId(planId)).thenReturn(Map.of());

        assertEquals(1, reader.listOfTicket(ticketId).size());
    }

    @Test
    void find_knownRow_returnsItsView() {
        UUID v1 = UUID.randomUUID();
        AgentPlanVersion row = row(1, v1);
        when(agentPlanVersionRepository.findById(row.getId())).thenReturn(Optional.of(row));
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId)).thenReturn(List.of(row));
        givenPlanWithLatest(1);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getDecisionsByVersionId(planId)).thenReturn(Map.of());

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
        givenPlanWithLatest(1);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getDecisionsByVersionId(planId)).thenReturn(Map.of());

        assertTrue(reader.findApproved(row.getId()).isEmpty());
    }

    @Test
    void findApproved_approvedVersion_returnsIt() {
        UUID v1 = UUID.randomUUID();
        AgentPlanVersion row = row(1, v1);
        when(agentPlanVersionRepository.findById(row.getId())).thenReturn(Optional.of(row));
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId)).thenReturn(List.of(row));
        givenPlanWithLatest(1);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getDecisionsByVersionId(planId))
                .thenReturn(Map.of(v1, decision(v1, PlanFeedbackDecision.APPROVE, null)));

        assertTrue(reader.findApproved(row.getId()).isPresent());
    }

    @Test
    void findLatest_twoVersions_returnsTheNewest() {
        UUID v1 = UUID.randomUUID();
        UUID v2 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1), row(2, v2)));
        givenPlanWithLatest(2);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1), version(v2, 2)));
        when(planQueryService.getDecisionsByVersionId(planId)).thenReturn(Map.of());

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
        givenPlanWithLatest(1);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getDecisionsByVersionId(planId))
                .thenReturn(Map.of(v1, decision(v1, PlanFeedbackDecision.APPROVE, null)));

        assertTrue(reader.hasApproved(ticketId));
    }

    @Test
    void hasApproved_latestProposed_returnsFalse() {
        UUID v1 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1)));
        givenPlanWithLatest(1);
        when(planQueryService.getVersionEntities(planId)).thenReturn(List.of(version(v1, 1)));
        when(planQueryService.getDecisionsByVersionId(planId)).thenReturn(Map.of());

        assertFalse(reader.hasApproved(ticketId));
    }

    @Test
    void countRejected_twoSentBack_returnsTwo() {
        UUID v1 = UUID.randomUUID();
        UUID v2 = UUID.randomUUID();
        UUID v3 = UUID.randomUUID();
        when(agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId))
                .thenReturn(List.of(row(1, v1), row(2, v2), row(3, v3)));
        givenPlanWithLatest(3);
        when(planQueryService.getVersionEntities(planId))
                .thenReturn(List.of(version(v1, 1), version(v2, 2), version(v3, 3)));
        when(planQueryService.getDecisionsByVersionId(planId)).thenReturn(Map.of(
                v1, decision(v1, PlanFeedbackDecision.REQUEST_CHANGES, "a"),
                v2, decision(v2, PlanFeedbackDecision.REQUEST_CHANGES, "b")));

        assertEquals(2L, reader.countRejected(ticketId));
    }
}
