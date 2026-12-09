package com.korur.oba.apps.kazan.ticket.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * One ticket with the fields agent work reads, deleted or not, and the organization of its board.
 * {@link com.korur.oba.apps.kazan.ticket.helper.KazanAgentTicketReader} turns it into the
 * {@link com.korur.oba.shrine.agent.dto.AgentTicketView} agent work gets. The status and the type are read as
 * text. The playbook ids are the incident's and the drill's; at most one is set, by the ticket's type.
 */
public interface AgentTicketProjection {

    UUID getId();

    String getKey();

    String getTitle();

    String getDescription();

    String getStatus();

    String getType();

    boolean getDeleted();

    UUID getBoardId();

    UUID getOrganizationId();

    UUID getIncidentPlaybookId();

    UUID getDrillPlaybookId();
}
