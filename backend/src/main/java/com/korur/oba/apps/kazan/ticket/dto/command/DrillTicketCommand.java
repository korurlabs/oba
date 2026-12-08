package com.korur.oba.apps.kazan.ticket.dto.command;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * The ticket a compliance drill's Start opens, with its text already rendered by the drill, so the
 * ticket domain needs no knowledge of drills, risks or playbooks.
 *
 * @param drillId     the drill the ticket runs; the drill has no other open ticket
 * @param title       the ticket title
 * @param description the ticket description: the drill's scenario, steps and objectives
 * @param assigneeId  the agent that executes the drill, already checked to be fireable by the caller
 * @param reviewerId  the person who reviews the drill's outcome
 */
public record DrillTicketCommand(UUID drillId, String title, String description,
                                 UUID assigneeId, UUID reviewerId) {
}
