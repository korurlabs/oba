package com.korur.oba.shrine.agent.dto;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * One runbook of the playbook a ticket is worked by, as agent work reads it: which runbook, and the plain-text
 * condition under which the agent runs it. The agent weighs the condition against the alert, runs the runbook or
 * skips it, and names its choice and the reason in a ticket comment.
 *
 * @param runbookId    the runbook's id in the ticket app
 * @param runbookKey   the runbook's key, "KRBK-01", which the agent reads the steps by
 * @param runbookTitle the runbook's title
 * @param condition    when to run this runbook, as the playbook's author wrote it
 */
public record AgentPlaybookRunbookView(UUID runbookId, String runbookKey, String runbookTitle, String condition) {
}
