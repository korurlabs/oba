package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.repository.AgentRunRepository;
import com.korur.oba.shrine.agent.service.AgentTicketRunReader;

/**
 * Skills' answer to whether agents ran on a ticket: the implementation of {@link AgentTicketRunReader}, the one
 * bean the ticket app calls to decide whether a ticket links to its runs in Skills.
 *
 * It reads Skills' own runs each time through {@link AgentRunRepository#findFirstByTicketIdOrderByCreatedAtDesc},
 * one row at most over the index on the ticket's runs, so a ticket detail pays one indexed lookup.
 */
@Component
@RequiredArgsConstructor
public class SkillsAgentTicketRunReader implements AgentTicketRunReader {

    private final AgentRunRepository agentRunRepository;

    @Override
    public boolean hasRuns(UUID ticketId) {
        // A ticket with a newest run has runs; reading one row is enough to answer.
        return agentRunRepository.findFirstByTicketIdOrderByCreatedAtDesc(ticketId).isPresent();
    }
}
