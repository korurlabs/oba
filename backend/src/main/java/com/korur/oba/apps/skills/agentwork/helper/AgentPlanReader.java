package com.korur.oba.apps.skills.agentwork.helper;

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
import com.korur.oba.apps.skills.agentwork.dto.AgentPlanVersionView;
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.agentwork.repository.AgentPlanVersionRepository;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.skills.plan.entity.Plan;
import com.korur.oba.apps.skills.plan.entity.PlanVersion;
import com.korur.oba.apps.skills.plan.enums.PlanFeedbackDecision;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;
import com.korur.oba.apps.skills.plan.service.PlanQueryService;

/**
 * Reads the versions of a ticket's AGENT plan with the plan's review state and the feedback people gave.
 *
 * The plan's own review state belongs to its newest version: a decision is given only on that version, once,
 * and cannot be withdrawn, and a new version opens the plan again. An older version is older, nothing more;
 * its feedback says what people decided on it.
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
        // An AGENT plan and its versions are deleted only with their organization, whose cascade deletes these
        // rows in the same statement. Rows without a plan therefore mean that delete committed between the two
        // reads: the ticket goes with its organization and has no plan left to show.
        if (plan.isEmpty()) {
            return List.of();
        }
        Map<UUID, PlanVersion> versionsById = new HashMap<>();
        for (PlanVersion version : planQueryService.getVersionEntities(plan.get().getId())) {
            versionsById.put(version.getId(), version);
        }
        Map<Integer, List<PlanFeedbackResponse>> feedbackByNumber = new HashMap<>();
        for (PlanFeedbackResponse item : planQueryService.getFeedback(plan.get().getId())) {
            feedbackByNumber.computeIfAbsent(item.versionNumber(), (Integer number) -> new ArrayList<>()).add(item);
        }
        int latestNumber = plan.get().getLatestVersionNumber();
        List<AgentPlanVersionView> views = new ArrayList<>(rows.size());
        for (AgentPlanVersion row : rows) {
            PlanVersion version = versionsById.get(row.getPlanVersionId());
            // The same delete, committed after the plan was read, takes every version at once. A version without
            // its text cannot be shown or built, so it is left out, and the list comes back empty, as it will once
            // the delete is done.
            if (version == null) {
                continue;
            }
            List<PlanFeedbackResponse> feedback = feedbackByNumber.getOrDefault(version.getNumber(), List.of());
            views.add(new AgentPlanVersionView(row, version.getContent(), version.getContentSha256(),
                    version.getNumber() == latestNumber ? plan.get().getReviewState() : null,
                    decisionOf(feedback), feedback));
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
     * @return the version, empty when there is none or it is not the newest version of an APPROVED plan
     */
    public Optional<AgentPlanVersionView> findApproved(UUID id) {
        return find(id).filter((AgentPlanVersionView view) -> view.reviewState() == PlanReviewState.APPROVED);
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
                .filter((AgentPlanVersionView view) -> view.reviewState() == PlanReviewState.APPROVED)
                .isPresent();
    }

    /**
     * @param ticketId the ticket
     * @return the number of versions of the ticket's plan a person sent back
     */
    public long countRejected(UUID ticketId) {
        return listOfTicket(ticketId).stream()
                .filter((AgentPlanVersionView view) -> view.decision() != null
                        && view.decision().decision() == PlanFeedbackDecision.REQUEST_CHANGES)
                .count();
    }

    /** The version's newest APPROVE or REQUEST_CHANGES; the feedback is oldest first, so the last one wins. */
    private static PlanFeedbackResponse decisionOf(List<PlanFeedbackResponse> feedback) {
        PlanFeedbackResponse decision = null;
        for (PlanFeedbackResponse item : feedback) {
            if (item.decision() != PlanFeedbackDecision.COMMENT) {
                decision = item;
            }
        }
        return decision;
    }
}
