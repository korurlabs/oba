package com.korur.oba.shrine.agent.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.agent.enums.AgentTicketStage;

/**
 * A ticket as agent work reads it: the few fields a plan run, a build run, a brief and a list of runs
 * need, never the ticket app's own entity.
 *
 * The ticket app builds it from its own rows each time agent work asks, through
 * {@link com.korur.oba.shrine.agent.service.AgentTicketReader}, so agent work always sees the ticket as it
 * is now and keeps no ticket data of its own that could fall behind.
 *
 * @param id             the ticket's id in the ticket app, the id agent runs and plans store
 * @param key            the ticket's key, "KZN-311"; it changes when the ticket moves to another board and
 *                       names the branch of the ticket's build run
 * @param title          the ticket's title
 * @param description    the ticket's description, or null when it has none
 * @param stage          the ticket's status by the name agent work knows it; only TODO starts a plan run and
 *                       DONE stops all work
 * @param deleted        whether the ticket was deleted; only a list of runs still reads a deleted ticket, so a
 *                       run of a deleted ticket keeps its key
 * @param boardId        the ticket's board
 * @param organizationId the organization of the ticket's board
 * @param withoutPullRequest whether the ticket's build run works a procedure instead of changing code, so it
 *                       may finish without a pull request and hands the ticket to review: true for a drill (a
 *                       procedure test, a response exercise or a chaos experiment) and for an incident worked by
 *                       a playbook
 * @param playbook       the playbook the ticket is worked by, with its runbooks and their conditions in order:
 *                       an incident's playbook or a drill's; null when the ticket names none or its playbook was
 *                       deleted since
 */
public record AgentTicketView(UUID id, String key, String title, String description, AgentTicketStage stage,
                              boolean deleted, UUID boardId, UUID organizationId, boolean withoutPullRequest,
                              AgentPlaybookView playbook) {
}
