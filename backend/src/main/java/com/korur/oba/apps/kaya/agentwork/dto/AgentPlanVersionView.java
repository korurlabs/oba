package com.korur.oba.apps.kaya.agentwork.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.entity.AgentPlanVersion;
import com.korur.oba.apps.kaya.agentwork.enums.AgentPlanState;

/**
 * One version of a ticket's AGENT plan as agent runs read it: the run's own row with the text people
 * review in Kaya and the state their decision gives it.
 *
 * @param row             the version's row of the agent run that submitted it
 * @param content         the plan text of the Kaya plan version
 * @param contentSha256   the SHA-256 of that text, which an approval is bound to
 * @param state           the state the decisions on the plan give the version
 * @param decidedByUserId the person who approved it or asked for changes; null while nobody decided
 * @param decidedAt       when that decision was given; null while nobody decided
 * @param decisionComment the comment of that decision; null when it has none
 */
public record AgentPlanVersionView(AgentPlanVersion row, String content, String contentSha256,
                                   AgentPlanState state, UUID decidedByUserId, Instant decidedAt,
                                   String decisionComment) {
}
