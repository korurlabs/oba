package com.korur.oba.apps.skills.agentwork.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.dto.response.AgentChatInputRef;

/**
 * Reads what people asked of an agent about a ticket in its thread in Updates, the inputs
 * {@link com.korur.oba.apps.skills.agentwork.helper.SkillsAgentChatInputWriter} keeps. A plan run's brief serves them
 * through {@link AgentRunQueryService#getBrief}, and the ticket's plan in Skills shows the same inputs through
 * {@link com.korur.oba.apps.skills.plan.service.PlanQueryService#getPlan}, so the people who decide a plan see the
 * text its agent read.
 */
public interface AgentChatInputQueryService {

    /**
     * The newest 20 chat inputs of a ticket, oldest first, like the thread shows them. Only inputs of people who are
     * still active members of the organization count, so an author who left never takes one of the 20 places.
     *
     * @param organizationId the organization of the ticket
     * @param ticketId       the ticket
     * @return at most 20 inputs with author name, text and time, oldest first; empty when the ticket has none
     */
    List<AgentChatInputRef> findNewestChatInputs(UUID organizationId, UUID ticketId);
}
