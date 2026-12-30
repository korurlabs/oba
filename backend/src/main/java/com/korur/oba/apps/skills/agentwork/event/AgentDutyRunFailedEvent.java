package com.korur.oba.apps.skills.agentwork.event;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.skills.agentwork.enums.AgentDutyRunFailure;

/**
 * Purpose:
 * Says that a run of a standing duty failed, so the person named for the duty can be told. A cancelled run never
 * gives this event, because a person's stop or change is no failure.
 *
 * Bigger picture:
 * It is published in the transaction that ends the run and handled after its commit, so an end that is rolled back
 * tells nobody and a notice that fails cannot undo the end or hold its locks.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 *
 * @param organizationId the organization of the duty
 * @param runId          the run that failed
 * @param dutyId         the duty the run belongs to
 * @param agentUserId    the agent of the run
 * @param failure        how the run failed
 */
public record AgentDutyRunFailedEvent(UUID organizationId, UUID runId, UUID dutyId, UUID agentUserId,
                                      AgentDutyRunFailure failure) {
}
