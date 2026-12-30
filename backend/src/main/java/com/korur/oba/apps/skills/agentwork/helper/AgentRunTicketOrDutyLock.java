package com.korur.oba.apps.skills.agentwork.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK

// 4. Internal
import com.korur.oba.apps.skills.agentwork.entity.AgentRun;
import com.korur.oba.apps.skills.agentwork.enums.AgentRunKind;
import com.korur.oba.apps.skills.duty.service.DutyQueryService;

/**
 * Purpose:
 * Takes the row a run works for before the run starts, ends or writes for its duty: the duty of a duty run, the ticket
 * of every other run.
 *
 * Bigger picture:
 * A failed end writes the ticket after the run. Without this lock it would hold the run row while it waits for a
 * person's change of the ticket, and that change waits for the run to cancel it: a deadlock. The start and the
 * end of a duty run wait for a change of the duty that is being saved, and later changes wait for them. A session's
 * finish or fail, a refused or lost fire, a time-out and an unpublished workflow end a run through this lock. A write
 * for the duty of a running run takes it too, so the duty stays as it is until the write is saved.
 *
 * Used by {@link com.korur.oba.apps.skills.agentwork.service.impl.AgentRunServiceImpl},
 * {@link com.korur.oba.apps.skills.agentwork.service.impl.AgentRunSweepServiceImpl} and
 * {@link com.korur.oba.apps.skills.agentwork.service.impl.AgentRunQueryServiceImpl}.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-29
 */
@Component
@RequiredArgsConstructor
public class AgentRunTicketOrDutyLock {

    private final AgentTicketLock agentTicketLock;
    private final DutyQueryService dutyQueryService;

    /**
     * Purpose:
     * Locks the duty or the ticket of the run until the caller's transaction ends.
     *
     * Bigger picture:
     * It runs inside the caller's read-write transaction, before the run row is written or locked. A ticket or duty
     * that is gone has no row to lock, and the caller still goes on, so nothing is answered.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-28
     * @updated 2026-12-29
     * @param run the run that is about to start, to end or to write for its duty
     */
    public void lockBeforeTheRun(AgentRun run) {
        // A duty run has no ticket, so its duty is locked; every other run locks its ticket.
        if (run.getKind() == AgentRunKind.DUTY) {
            dutyQueryService.lockDuty(run.getOrganizationId(), run.getDutyId());
        } else {
            agentTicketLock.lock(run.getOrganizationId(), run.getTicketId());
        }
    }
}
