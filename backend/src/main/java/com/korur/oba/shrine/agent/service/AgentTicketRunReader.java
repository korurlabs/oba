package com.korur.oba.shrine.agent.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The read the ticket app makes of agent work: whether agents ever ran on a ticket.
 *
 * A ticket in the ticket app (Kazan) links to its runs in Skills, the page that shows what agents did on it. A
 * ticket keeps those runs after its agents are unassigned, so the link stays while runs exist, not only while an
 * agent is assigned.
 *
 * The runs live in agent work (Skills), and the two apps never import each other's packages. This interface sits
 * in shrine, which both may use, so Skills implements it as a Spring bean,
 * {@link com.korur.oba.apps.skills.agentwork.helper.SkillsAgentTicketRunReader}, and Kazan's ticket detail calls it
 * through {@link com.korur.oba.apps.kazan.ticket.service.impl.TicketQueryServiceImpl} without knowing Skills. Both
 * apps share one database, so the answer holds every run stored so far and Kazan keeps no copy of the runs.
 */
public interface AgentTicketRunReader {

    /**
     * Tells whether any agent run, of any kind and in any state, was ever stored for the ticket.
     *
     * @param ticketId the ticket, which the caller already read in its organization
     * @return true when the ticket has at least one agent run
     */
    boolean hasRuns(UUID ticketId);
}
