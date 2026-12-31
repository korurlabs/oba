package com.korur.oba.apps.skills.agentwork.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Queues the daily run of a standing duty for the server's own job, and checks whether the day that ended passed
 * without a run.
 *
 * Bigger picture:
 * No person is signed in when a duty starts or its ended day is checked, so this service takes no user and checks no
 * access. It must not be exposed to a request: any caller could spend a session of the agent's owner, or use up the
 * check of a day.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-30
 * @updated 2026-12-30
 */
public interface AgentDutyRunService {

    /**
     * Purpose:
     * Queues the run of today for a duty that is due, and settles today for the duty in the same transaction.
     *
     * Bigger picture:
     * Of several calls for one UTC day only one queues a run, also when two servers call at the same moment. A duty
     * that is held back, by an inactive organization, an open run, its daily maximum or an agent that can not be
     * started, stays due, so a later call on the same UTC day can still queue its run. A failure stores neither the run
     * nor the settled day and reaches the caller.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     * @param organizationId the organization of the duty
     * @param dutyId         the duty id
     * @return true when this call queued the run of the day; false when there was nothing to queue
     */
    boolean queueDailyRun(UUID organizationId, UUID dutyId);

    /**
     * Purpose:
     * Checks the UTC day that ended for a duty, and asks for the notice to the duty's named person when the duty was
     * due on that day and had no run.
     *
     * Bigger picture:
     * The notice of a day is asked for at most once, also when two servers call at the same moment, because only the
     * call that settles the day may ask for it. The first check of a duty, or the first after its checked day was
     * cleared, asks for nothing: nobody watched the duty before it. When that first check comes after the start time
     * of the duty, today is settled too, so today is never told either. After several days without a check only the
     * last ended day is told. The day of an organization that is not active is settled without a notice. A failure
     * rolls the settled day back together with the notice and reaches the caller, so a later call can check the day
     * again.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-30
     * @updated 2026-12-30
     * @param organizationId the organization of the duty
     * @param dutyId         the duty id
     * @return true when this call asked for the notice of the day that ended; false when there was nothing to tell
     */
    boolean checkEndedDay(UUID organizationId, UUID dutyId);
}
