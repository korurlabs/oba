package com.korur.oba.shrine.agent.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal

/**
 * The playbook a ticket is worked by, as agent work reads it: the scenario and its runbooks in the order the
 * playbook gives them, each with the condition under which it is run. An incident opened by an alert route
 * carries the route's playbook; a response exercise, and a chaos experiment with a response under test, carry
 * the drill's.
 *
 * @param id          the playbook's id in the ticket app
 * @param key         the playbook's key, "KPBK-01"
 * @param title       the playbook's title
 * @param description the scenario the playbook answers, or null when it has none
 * @param runbooks    the playbook's runbooks in order, each with its condition; never empty
 */
public record AgentPlaybookView(UUID id, String key, String title, String description,
                                List<AgentPlaybookRunbookView> runbooks) {
}
