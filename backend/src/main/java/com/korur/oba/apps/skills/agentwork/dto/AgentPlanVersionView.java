package com.korur.oba.apps.skills.agentwork.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.skills.plan.dto.response.PlanFeedbackResponse;
import com.korur.oba.apps.skills.plan.enums.PlanReviewState;

/**
 * One version of a ticket's AGENT plan as agent runs read it: the run's own row with the text people
 * review in Skills, the plan's review state and the feedback people gave on the version.
 *
 * A decision is given only on the newest version and a new version opens the plan again, so the plan's
 * review state belongs to its newest version alone; an older version carries none.
 *
 * @param row           the version's row of the agent run that submitted it
 * @param content       the plan text of the Skills plan version
 * @param contentSha256 the SHA-256 of that text, which an approval is bound to
 * @param reviewState   the plan's review state when this is its newest version; null for an older version
 * @param decision      the newest APPROVE or REQUEST_CHANGES given on the version; null while nobody decided
 * @param feedback      every feedback given on the version, oldest first
 */
public record AgentPlanVersionView(AgentPlanVersion row, String content, String contentSha256,
                                   PlanReviewState reviewState, PlanFeedbackResponse decision,
                                   List<PlanFeedbackResponse> feedback) {
}
