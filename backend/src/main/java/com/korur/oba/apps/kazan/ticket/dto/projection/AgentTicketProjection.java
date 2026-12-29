package com.korur.oba.apps.kazan.ticket.dto.projection;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * One ticket with the fields agent work reads, deleted or not, and the organization of its board.
 * {@link com.korur.oba.apps.kazan.ticket.helper.KazanAgentTicketReader} turns it into the
 * {@link com.korur.oba.shrine.agent.dto.AgentTicketView} or the
 * {@link com.korur.oba.shrine.agent.dto.AgentTicketOrigin} agent work gets. The status and the type are read as
 * text. The incident's playbook id tells whether an incident is worked by a playbook. The scenario and the success
 * criteria are null on a ticket that is no drill. The creator is null when a system actor made the ticket, and a
 * previous ticket id is set only on a drill or an expiration ticket that follows an earlier one.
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

    String getDrillScenario();

    String getDrillSuccessCriteria();

    UUID getCreatedById();

    Instant getCreatedAt();

    UUID getDrillPreviousTicketId();

    UUID getExpirationPreviousTicketId();
}
