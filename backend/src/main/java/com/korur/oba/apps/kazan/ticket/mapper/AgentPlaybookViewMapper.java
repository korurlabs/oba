package com.korur.oba.apps.kazan.ticket.mapper;

// 1. Framework-level

// 2. Third-party
import org.mapstruct.InjectionStrategy;
import org.mapstruct.Mapper;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookDetailResponse;
import com.korur.oba.apps.kazan.playbook.dto.response.PlaybookRunbookResponse;
import com.korur.oba.shrine.agent.dto.AgentPlaybookRunbookView;
import com.korur.oba.shrine.agent.dto.AgentPlaybookView;

/**
 * Maps the detail of the playbook a ticket is worked by to the view agent work reads, so the agent receives the
 * scenario and every runbook with its condition in the playbook's order, and no Kazan type leaves this app.
 */
@Mapper(componentModel = "spring", injectionStrategy = InjectionStrategy.CONSTRUCTOR)
public interface AgentPlaybookViewMapper {

    /**
     * Maps a playbook detail to the agent's view of it, its runbooks in the same order.
     */
    AgentPlaybookView toAgentPlaybook(PlaybookDetailResponse playbook);

    /**
     * Maps one runbook entry of a playbook, with its condition, to the agent's view of it.
     */
    AgentPlaybookRunbookView toAgentPlaybookRunbook(PlaybookRunbookResponse entry);
}
