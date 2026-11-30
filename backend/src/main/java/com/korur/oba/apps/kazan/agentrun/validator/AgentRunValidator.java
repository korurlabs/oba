package com.korur.oba.apps.kazan.agentrun.validator;

// 1. Framework-level
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentRunConstant;
import com.korur.oba.apps.kazan.agentrun.constant.AgentRunExceptionLogConstant;
import com.korur.oba.apps.kazan.agentrun.entity.AgentRun;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.enums.ExceptionApiError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.TooManyRequestsException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Refuses agent run requests: a second open run on a ticket, a ticket over its plan runs of the day,
 * a run of another agent, and a start on a run that is not QUEUED or whose ticket is closed. Each
 * refusal is logged before it is thrown.
 */
@Component
@RequiredArgsConstructor
public class AgentRunValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentRunValidator.class);

    private final LoggingService loggingService;

    /**
     * Ensures the ticket has no QUEUED or RUNNING run, so a new run never competes with one on the
     * same branch.
     *
     * @param openRunExists whether the ticket has an open run
     * @param ticketId      the ticket
     * @param agentUserId   the agent a run was asked for
     * @throws ConflictException STA_AGENT_RUN_OPEN naming the ticket
     */
    public void ensureNoOpenRun(boolean openRunExists, UUID ticketId, UUID agentUserId) {
        if (!openRunExists) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_ALREADY_OPEN,
                ticketId, agentUserId);
        throw openRun(ticketId);
    }

    /**
     * Turns a store that failed on the one-open-run-per-ticket index into the same refusal as the
     * check before it: another run was queued between the check and the store. Any other failure is
     * left to the caller, which re-throws it.
     *
     * @param exception   the failure of the store
     * @param ticketId    the ticket
     * @param agentUserId the agent a run was asked for
     * @throws ConflictException STA_AGENT_RUN_OPEN naming the ticket when the index refused the run
     */
    public void ensureNoParallelRun(DataIntegrityViolationException exception, UUID ticketId, UUID agentUserId) {
        if (!violatesOpenRunConstraint(exception)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_OPENED_IN_PARALLEL,
                ticketId, agentUserId);
        throw openRun(ticketId);
    }

    /**
     * Ensures the ticket created fewer PLAN runs in the window than it may.
     *
     * @param planRuns    the PLAN runs the ticket created in the window, in any state
     * @param maxPlanRuns the most it may create
     * @param retryAfter  how long until the oldest of them leaves the window
     * @param ticketId    the ticket
     * @param agentUserId the agent a run was asked for
     * @throws TooManyRequestsException GEN_API_004 naming the limit, with the wait before a retry
     */
    public void ensurePlanRunCapNotReached(long planRuns, int maxPlanRuns, Duration retryAfter, UUID ticketId,
                                           UUID agentUserId) {
        if (planRuns < maxPlanRuns) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.PLAN_RUN_CAP_REACHED,
                ticketId, agentUserId, planRuns);
        throw new TooManyRequestsException(ExceptionApiError.TOO_MANY_REQUESTS,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString(),
                        AgentRunConstant.FIELD_PLAN_RUNS_PER_DAY, maxPlanRuns),
                retryAfter);
    }

    /**
     * Ensures the run belongs to the calling agent, so one agent's session never acts on another's run.
     *
     * @param run      the run
     * @param callerId the calling agent
     * @throws ForbiddenException SEC_AGENT_RUN_OF_ANOTHER_AGENT naming the run
     */
    public void ensureRunOfCaller(AgentRun run, UUID callerId) {
        if (run.getAgentUserId().equals(callerId)) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_OF_ANOTHER_AGENT,
                run.getId(), callerId);
        throw new ForbiddenException(ExceptionDomainKazanError.SEC_AGENT_RUN_OF_ANOTHER_AGENT,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString()));
    }

    /**
     * @param runId          the run asked for
     * @param organizationId the organization of the caller
     * @return NOT_AGENT_RUN_FOUND naming the run, logged
     */
    public NotFoundException runNotFound(UUID runId, UUID organizationId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_NOT_FOUND,
                runId, organizationId);
        return new NotFoundException(ExceptionDomainKazanError.NOT_AGENT_RUN_FOUND,
                Map.of(AgentRunConstant.FIELD_RUN_ID, runId.toString()));
    }

    /**
     * @param run the run that is not QUEUED
     * @return STA_AGENT_RUN_NOT_QUEUED naming the run and its state, logged
     */
    public ConflictException notQueued(AgentRun run) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_NOT_QUEUED,
                run.getId(), run.getState());
        return new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_NOT_QUEUED,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString(),
                        AgentRunConstant.FIELD_STATE, run.getState().name()));
    }

    /**
     * @param run the run whose ticket is gone, DONE or no longer assigned to its agent
     * @return STA_AGENT_RUN_TICKET_CLOSED naming the run, logged
     */
    public ConflictException ticketClosed(AgentRun run) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_TICKET_CLOSED,
                run.getId(), run.getTicketId());
        return new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_TICKET_CLOSED,
                Map.of(AgentRunConstant.FIELD_RUN_ID, run.getId().toString()));
    }

    /**
     * A build or fix run serves the ticket text its approved plan was made from; a run whose plan or
     * plan run no longer holds that text cannot start without serving a later edit instead.
     *
     * @param run the build or fix run
     * @return the failure, logged at error, for the caller to throw
     */
    public IllegalStateException planTextMissing(AgentRun run) {
        loggingService.error(LOG_PREFIX, LogLayer.VALIDATOR, AgentRunExceptionLogConstant.RUN_PLAN_TEXT_MISSING,
                run.getId(), run.getPlanId());
        return new IllegalStateException(AgentRunExceptionLogConstant.RUN_PLAN_TEXT_MISSING);
    }

    private static ConflictException openRun(UUID ticketId) {
        return new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_OPEN,
                Map.of(AgentRunConstant.FIELD_TICKET_ID, ticketId.toString()));
    }

    /**
     * Whether a store failed on the one-open-run-per-ticket index. The first constraint violation
     * among the causes names the constraint.
     */
    private static boolean violatesOpenRunConstraint(DataIntegrityViolationException exception) {
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof ConstraintViolationException violation) {
                return AgentRunConstant.OPEN_RUN_UNIQUE_CONSTRAINT.equalsIgnoreCase(violation.getConstraintName());
            }
            cause = cause.getCause();
        }
        return false;
    }
}
