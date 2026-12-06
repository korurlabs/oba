package com.korur.oba.shrine.agent.routine.service;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.routine.core.dto.RoutineFireResult;
import com.korur.oba.shrine.agent.dto.response.AgentResponse;
import com.korur.oba.shrine.agent.routine.dto.request.AgentRoutineSetRequest;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Sets, removes and fires the routine of a ROUTINE agent. The routine secret is stored encrypted and
 * leaves this service only towards the vendor; no response, log or audit entry carries it.
 */
public interface AgentRoutineService {

    /**
     * Sets the agent's routine, replacing the one it had. A replaced routine loses its last fire
     * result, which described the old routine.
     *
     * @param actor          the calling ADMIN
     * @param organizationId the organization
     * @param agentId        the agent's user id
     * @param request        the routine id and secret
     * @return the agent with its routine, showing only the secret prefix
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException AGT_NOT_001 for an unknown
     *         id, a person or another organization's agent
     * @throws com.korur.oba.dojo.exception.internal.business.ValidationException AGT_VAL_003 for an API
     *         agent, AGT_VAL_002 when the id does not have the provider's format
     */
    AgentResponse set(User actor, UUID organizationId, UUID agentId, AgentRoutineSetRequest request);

    /**
     * Removes the agent's routine, so an assignment fires nothing; an agent without one is left
     * unchanged.
     *
     * @throws com.korur.oba.dojo.exception.internal.business.NotFoundException AGT_NOT_001 for an unknown
     *         id, a person or another organization's agent
     */
    void remove(User actor, UUID organizationId, UUID agentId);

    /**
     * Finds the person an agent would run for if its routine fired now. Every check of {@link #fire}
     * applies, so a run is created only for an agent that can be fired; a person or another
     * organization's user is an ordinary empty answer.
     *
     * @param organizationId the organization
     * @param userId         the user
     * @return the agent's owner, or empty, with the reason logged, unless the user is an ACTIVE ROUTINE
     *         agent of the organization with a routine and an owner who is an ACTIVE person and an
     *         ACTIVE member of the organization
     */
    Optional<UUID> findFiringOwner(UUID organizationId, UUID userId);

    /**
     * Fires the routine of an agent with the given text as its only input, and records the result on
     * the routine. Runs on the caller's thread: the caller puts it off the request thread. A vendor
     * failure is recorded and returned, not thrown.
     *
     * The agent's owner is checked at every fire, not only when the agent was assigned: an agent whose
     * owner left the organization, was disabled or is no person fires nothing, because nobody would
     * answer for the run.
     *
     * @param organizationId the organization of the agent
     * @param userId         the agent
     * @param fireText       the text the routine receives
     * @return the fire result, or empty, with the reason logged, unless {@link #findFiringOwner} finds
     *         an owner
     */
    Optional<RoutineFireResult> fire(UUID organizationId, UUID userId, String fireText);
}
