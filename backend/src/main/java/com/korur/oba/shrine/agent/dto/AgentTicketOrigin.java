package com.korur.oba.shrine.agent.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Where a live ticket comes from and whether anyone ever took it on: who made it, when, whether anyone is or
 * was assigned to it and whether it follows an earlier ticket.
 *
 * Bigger picture:
 * An agent may only be put on a ticket it made itself, so agent work asks for these facts through
 * {@link com.korur.oba.shrine.agent.service.AgentTicketReader#findOrigin}. They are kept apart from
 * {@link AgentTicketView}, which carries the text and stage every run needs.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 * @param createdByUserId the user who made the ticket, a person or an agent, also when that user was deleted
 *                        since; null when a system actor made it
 * @param createdAt       when the ticket was made
 * @param everAssigned    whether the ticket has or ever had an assignee, a person or an agent; a removed assignee
 *                        counts, so a person who took an agent off the ticket is not overruled
 * @param successor       whether the ticket follows an earlier drill or expiration ticket. Such a ticket gets
 *                        the creator of the earlier one, so its creator does not prove who made it
 */
public record AgentTicketOrigin(UUID createdByUserId, Instant createdAt, boolean everAssigned, boolean successor) {
}
