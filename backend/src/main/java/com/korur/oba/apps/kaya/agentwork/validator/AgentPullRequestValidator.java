package com.korur.oba.apps.kaya.agentwork.validator;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentPullRequestConstant;
import com.korur.oba.apps.kaya.agentwork.constant.AgentPullRequestExceptionLogConstant;
import com.korur.oba.apps.kaya.agentwork.entity.AgentPullRequest;
import com.korur.oba.apps.kaya.core.exception.enums.ExceptionDomainKayaError;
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
        return new NotFoundException(ExceptionDomainKayaError.AGW_PULL_REQUEST_NOT_FOUND,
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
        throw new ConflictException(ExceptionDomainKayaError.AGW_RUN_NOT_HELD,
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
        return new ConflictException(ExceptionDomainKayaError.AGW_RUN_NOT_FIREABLE,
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
        return new ConflictException(ExceptionDomainKayaError.AGW_RUN_HELD_AGAIN, heldErrorValues(pullRequest));
    }

    /**
     * Builds the refusal for a review send that would release a run held on another head than the one
     * the send names, or a run held after the agent panel loaded, so held agent configuration paths are
     * never released without the person having seen them. The refusal names the head the run is held on
     * and the paths that hold it, so the reloaded panel shows exactly what the next send releases.
     *
     * @param pullRequest      the pull request under its row lock, with the run held
     * @param namedHeldHeadSha the held head the send named, or null when the panel showed no hold
     * @return STA_AGENT_RUN_HELD_ON_OTHER_HEAD naming the ticket, the held head and the held paths
     */
    public ConflictException heldOnOtherHead(AgentPullRequest pullRequest, String namedHeldHeadSha) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentPullRequestExceptionLogConstant.RUN_HELD_ON_OTHER_HEAD,
                pullRequest.getId(), pullRequest.getTicketId(), pullRequest.getHeldHeadSha(), namedHeldHeadSha);
        return new ConflictException(ExceptionDomainKayaError.AGW_RUN_HELD_ON_OTHER_HEAD,
                heldErrorValues(pullRequest));
    }

    /**
     * Builds the refusal for a retry that finds under its locks a run held after it read the ticket: the
     * check before a fire held the run while the retry waited. The held run's review comments are the pull
     * request's pending fix again, so queuing them for the retry as well would send them to the agent
     * twice. The person pressed Retry without having seen the held agent configuration paths, so the
     * retry does not release the hold either. The refusal names the head the run is held on and the paths
     * that hold it, so the reloaded panel shows what the next retry releases.
     *
     * @param pullRequest the pull request under its row lock, with the run held
     * @return STA_AGENT_RUN_HELD_DURING_RETRY naming the ticket, the held head and the held paths
     */
    public ConflictException heldDuringRetry(AgentPullRequest pullRequest) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentPullRequestExceptionLogConstant.RUN_HELD_DURING_RETRY,
                pullRequest.getId(), pullRequest.getTicketId(), pullRequest.getHeldRunKind(),
                pullRequest.getHeldHeadSha());
        return new ConflictException(ExceptionDomainKayaError.AGW_RUN_HELD_DURING_RETRY,
                heldErrorValues(pullRequest));
    }

    /**
     * Builds the refusal for a review send whose comments were read before another send, or the pending
     * fix, queued a FIX run that took comments: that run may serve some of the same comments, and a
     * second FIX run would ask the agent to fix them twice and spend a fix run on it.
     *
     * @param ticketId     the ticket
     * @param servedBefore when the newest FIX run that took comments was created as the send read the
     *                     comments, or null when there was none
     * @param servedNow    the same under the send's locks
     * @return STA_AGENT_REVIEW_SENT_MEANWHILE naming the ticket
     */
    public ConflictException reviewSentMeanwhile(UUID ticketId, Instant servedBefore, Instant servedNow) {
        loggingService.warn(LOG_PREFIX, LogLayer.VALIDATOR, AgentPullRequestExceptionLogConstant.REVIEW_SENT_MEANWHILE,
                ticketId, servedBefore, servedNow);
        return new ConflictException(ExceptionDomainKayaError.AGW_REVIEW_SENT_MEANWHILE,
                Map.of(AgentPullRequestConstant.FIELD_TICKET_ID, ticketId.toString()));
    }

    /**
     * The ticket, the head the run is held on and the paths that hold it; an unreadable file list names
     * no path.
     */
    private static Map<String, Object> heldErrorValues(AgentPullRequest pullRequest) {
        Map<String, Object> errorValues = new LinkedHashMap<>();
        errorValues.put(AgentPullRequestConstant.FIELD_TICKET_ID, pullRequest.getTicketId().toString());
        errorValues.put(AgentPullRequestConstant.FIELD_HELD_HEAD_SHA, pullRequest.getHeldHeadSha());
        errorValues.put(AgentPullRequestConstant.FIELD_HELD_PATHS,
                pullRequest.getHeldPaths() == null ? List.of() : List.of(pullRequest.getHeldPaths()));
        return errorValues;
    }
}
