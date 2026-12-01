package com.korur.oba.apps.kazan.agentrun.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.agentrun.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kazan.agentrun.constant.AgentPullRequestExceptionLogConstant;
import com.korur.oba.apps.kazan.agentrun.entity.AgentPullRequest;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Refusals of the changes a person makes to the pull request of an agent run.
 */
@Component
@RequiredArgsConstructor
public class AgentPullRequestValidator {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentPullRequestValidator.class);

    private final LoggingService loggingService;

    /**
     * Builds the refusal for a ticket without an open pull request of an agent run.
     *
     * @param ticketId       the ticket
     * @param organizationId the caller's organization
     * @return NOT_AGENT_PULL_REQUEST_FOUND naming the ticket
     */
    public NotFoundException pullRequestNotFound(UUID ticketId, UUID organizationId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentPullRequestExceptionLogConstant.PULL_REQUEST_NOT_FOUND,
                ticketId, organizationId);
        return new NotFoundException(ExceptionDomainKazanError.NOT_AGENT_PULL_REQUEST_FOUND,
                Map.of(AgentPullRequestConstant.FIELD_TICKET_ID, ticketId.toString()));
    }

    /**
     * Builds the refusal for a review sent while the organization has no GitHub connection, so the
     * comments to send cannot be read.
     *
     * @param ticketId       the ticket
     * @param organizationId the caller's organization
     * @return NOT_GITHUB_NOT_CONFIGURED naming the ticket
     */
    public NotFoundException githubNotConfigured(UUID ticketId, UUID organizationId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentPullRequestExceptionLogConstant.GITHUB_NOT_CONFIGURED,
                ticketId, organizationId);
        return new NotFoundException(ExceptionDomainKazanError.NOT_GITHUB_NOT_CONFIGURED,
                Map.of(AgentPullRequestConstant.FIELD_TICKET_ID, ticketId.toString()));
    }

    /**
     * Ensures a run is held on the pull request, so a release never queues a run nobody held.
     *
     * @param pullRequest the pull request, read under its row lock
     * @throws ConflictException STA_AGENT_RUN_NOT_HELD naming the ticket
     */
    public void ensureRunHeld(AgentPullRequest pullRequest) {
        if (pullRequest.getHeldRunKind() != null) {
            return;
        }
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentPullRequestExceptionLogConstant.RUN_NOT_HELD,
                pullRequest.getId(), pullRequest.getTicketId());
        throw new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_NOT_HELD,
                Map.of(AgentPullRequestConstant.FIELD_TICKET_ID, pullRequest.getTicketId().toString()));
    }

    /**
     * Builds the refusal for a release whose agent cannot be fired, so the hold stays and the
     * person sees why nothing started.
     *
     * @param ticketId    the ticket
     * @param agentUserId the agent
     * @return STA_AGENT_RUN_NOT_FIREABLE naming the ticket
     */
    public ConflictException agentNotFireable(UUID ticketId, UUID agentUserId) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentPullRequestExceptionLogConstant.AGENT_NOT_FIREABLE,
                ticketId, agentUserId);
        return new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_NOT_FIREABLE,
                Map.of(AgentPullRequestConstant.FIELD_TICKET_ID, ticketId.toString()));
    }

    /**
     * Builds the refusal for a release on a pull request whose head moved since the hold, when the
     * files of the new head keep the run held, so the person reads the new diff before releasing it.
     * The refusal names the head the run is now held on and the agent configuration paths that hold
     * it, the same paths the hold's ticket comment names, so the person's next release is a release
     * of exactly that head. An unreadable file list names no path.
     *
     * @param pullRequest the pull request as the release left it, with the run still held
     * @return STA_AGENT_RUN_HELD_AGAIN naming the ticket, the held head and the held paths
     */
    public ConflictException runHeldAgain(AgentPullRequest pullRequest) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentPullRequestExceptionLogConstant.RUN_HELD_AGAIN,
                pullRequest.getId(), pullRequest.getTicketId());
        Map<String, Object> errorValues = new LinkedHashMap<>();
        errorValues.put(AgentPullRequestConstant.FIELD_TICKET_ID, pullRequest.getTicketId().toString());
        errorValues.put(AgentPullRequestConstant.FIELD_HELD_HEAD_SHA, pullRequest.getHeldHeadSha());
        errorValues.put(AgentPullRequestConstant.FIELD_HELD_PATHS,
                pullRequest.getHeldPaths() == null ? List.of() : List.of(pullRequest.getHeldPaths()));
        return new ConflictException(ExceptionDomainKazanError.STA_AGENT_RUN_HELD_AGAIN, errorValues);
    }
}
