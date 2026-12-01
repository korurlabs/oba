package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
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

/**
 * Reads the versions of a ticket's AGENT plan with the state people's decisions give them.
 *
 * The state is derived from the plan feedback, never stored: a version with a REQUEST_CHANGES is REJECTED;
 * the latest version is APPROVED with an APPROVE and PROPOSED without a decision; any other version is
 * SUPERSEDED. A decision on an AGENT plan is given once per version and cannot be withdrawn, so a version's
 * state changes only when a person decides it or a newer version replaces it.
 */
@Component
@RequiredArgsConstructor
public class AgentPlanReader {

    private final AgentPlanVersionRepository agentPlanVersionRepository;
    private final PlanQueryService planQueryService;

    /**
     * Reads every version of a ticket's plan.
     *
     * @param ticketId the ticket
     * @return the versions, oldest first; empty while no run of the ticket submitted a plan
     */
    public List<AgentPlanVersionView> listOfTicket(UUID ticketId) {
        List<AgentPlanVersion> rows = agentPlanVersionRepository.findAllByTicketIdOrderByVersionNumberAsc(ticketId);
        if (rows.isEmpty()) {
            return List.of();
        }
        AgentPlanVersion first = rows.get(0);
        Optional<Plan> plan = planQueryService.findAgentPlan(first.getOrganizationId(), ticketId);
        if (plan.isEmpty()) {
            return List.of();
        }
        Map<UUID, PlanVersion> versionsById = new HashMap<>();
        for (PlanVersion version : planQueryService.getVersionEntities(plan.get().getId())) {
            versionsById.put(version.getId(), version);
        }
        Map<UUID, PlanFeedback> decisions = planQueryService.getDecisionsByVersionId(plan.get().getId());
        int latestNumber = plan.get().getLatestVersionNumber();
        List<AgentPlanVersionView> views = new ArrayList<>(rows.size());
        for (AgentPlanVersion row : rows) {
            PlanVersion version = versionsById.get(row.getPlanVersionId());
            if (version == null) {
                continue;
            }
            PlanFeedback decision = decisions.get(version.getId());
            views.add(new AgentPlanVersionView(row, version.getContent(), version.getContentSha256(),
                    stateOf(version.getNumber() == latestNumber, decision),
                    decision == null ? null : decision.getReviewerId(),
                    decision == null ? null : decision.getCreatedAt(),
                    decision == null ? null : decision.getComment()));
        }
        return views;
    }

    /**
     * Reads one version of a ticket's plan.
     *
     * @param id the version's row, as a run or a pull request names it
     * @return the version, empty when there is none
     */
    public Optional<AgentPlanVersionView> find(UUID id) {
        return agentPlanVersionRepository.findById(id)
                .flatMap((AgentPlanVersion row) -> listOfTicket(row.getTicketId()).stream()
                        .filter((AgentPlanVersionView view) -> view.row().getId().equals(id))
                        .findFirst());
    }

    /**
     * Reads one version of a ticket's plan while it is approved.
     *
     * @param id the version's row
     * @return the version, empty when there is none or it is not APPROVED
     */
    public Optional<AgentPlanVersionView> findApproved(UUID id) {
        return find(id).filter((AgentPlanVersionView view) -> view.state() == AgentPlanState.APPROVED);
    }

    /**
     * Reads the newest version of a ticket's plan.
     *
     * @param ticketId the ticket
     * @return the version with the highest number, empty while there is none
     */
    public Optional<AgentPlanVersionView> findLatest(UUID ticketId) {
        List<AgentPlanVersionView> views = listOfTicket(ticketId);
        return views.isEmpty() ? Optional.empty() : Optional.of(views.get(views.size() - 1));
    }

    /**
     * @param ticketId the ticket
     * @return whether the newest version of the ticket's plan is approved
     */
    public boolean hasApproved(UUID ticketId) {
        return findLatest(ticketId)
                .filter((AgentPlanVersionView view) -> view.state() == AgentPlanState.APPROVED)
                .isPresent();
    }

    /**
     * @param ticketId the ticket
     * @return the number of versions of the ticket's plan a person sent back
     */
    public long countRejected(UUID ticketId) {
        return listOfTicket(ticketId).stream()
                .filter((AgentPlanVersionView view) -> view.state() == AgentPlanState.REJECTED)
                .count();
    }

    private static AgentPlanState stateOf(boolean latest, PlanFeedback decision) {
        if (decision != null && decision.getDecision() == PlanFeedbackDecision.REQUEST_CHANGES) {
            return AgentPlanState.REJECTED;
        }
        if (!latest) {
            return AgentPlanState.SUPERSEDED;
        }
        return decision == null ? AgentPlanState.PROPOSED : AgentPlanState.APPROVED;
    }
}
