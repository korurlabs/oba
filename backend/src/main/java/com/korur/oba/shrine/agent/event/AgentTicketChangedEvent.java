package com.korur.oba.shrine.agent.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.enums.AgentTicketStage;

/**
 * Published by the ticket app inside the transaction of a change to a ticket that has at least one agent
 * among its assignees, when the change touches what agent work keeps of it: its title, description, stage,
 * board or key. Agent work keeps its own copy of the ticket from this event, so a plan, a brief and a
 * branch are made from the ticket as it is now without reading the ticket app.
 *
 * The consumer listens synchronously, so the copy and the change commit or roll back together.
 *
 * @param organizationId organization of the ticket's board
 * @param boardId        the ticket's board
 * @param ticketId       the ticket
 * @param key            key of the ticket, "KZN-311"
 * @param title          title of the ticket
 * @param description    description of the ticket, or null when it has none
 * @param stage          the ticket's stage after the change
 */
public record AgentTicketChangedEvent(UUID organizationId,
                                      UUID boardId,
                                      UUID ticketId,
                                      String key,
                                      String title,
                                      String description,
                                      AgentTicketStage stage) {
}
