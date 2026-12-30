package com.korur.oba.apps.kaya.agentwork.service;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Queues the daily run of a standing duty for the server's own job.
 *
 * Bigger picture:
 * No person is signed in when a duty starts, so this service takes no user and checks no access. It must not be exposed
 * to a request: any caller could spend a session of the agent's owner.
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
}
