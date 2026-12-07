package com.korur.oba.apps.kazan.pullrequest.listener;

// 1. Framework-level
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.pullrequest.constant.listener.AgentPullRequestShareListenerLogConstant.*;

import com.korur.oba.apps.kazan.board.entity.BoardMember;
import com.korur.oba.apps.kazan.board.enums.BoardMemberSpecialtyType;
import com.korur.oba.apps.kazan.board.service.BoardMemberQueryService;
import com.korur.oba.apps.kazan.comment.service.CommentService;
import com.korur.oba.apps.kazan.pullrequest.constant.PullRequestShareConstant;
import com.korur.oba.apps.kazan.pullrequest.dto.request.PullRequestShareCreateRequest;
import com.korur.oba.apps.kazan.pullrequest.dto.response.PullRequestShareResponse;
import com.korur.oba.apps.kazan.pullrequest.enums.PullRequestShareStatus;
import com.korur.oba.apps.kazan.pullrequest.helper.AgentPullRequestReviewerSelector;
import com.korur.oba.apps.kazan.pullrequest.service.PullRequestShareService;
import com.korur.oba.apps.kazan.pullrequest.validator.PullRequestShareValidator;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestRunLink;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestRunLinkQueryService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketLabel;
import com.korur.oba.apps.kazan.ticket.entity.TicketReviewer;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.agent.event.AgentPullRequestLinkedEvent;
import com.korur.oba.shrine.agent.event.AgentPullRequestMergedEvent;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Shares the pull request an agent's BUILD run opened in the organization's pull requests channel, in the
 * agent's name, with status IN_REVIEW, the ticket's key as note and reviewers chosen by
 * {@link AgentPullRequestReviewerSelector}. Agent work publishes the {@link AgentPullRequestLinkedEvent} when
 * the run's finish links the pull request; this listener makes the share through
 * {@link PullRequestShareService#createShare}, with every check that method makes of a person's share.
 *
 * The server makes the share, so no request passes
 * {@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor} for it. The listener applies
 * the checks that interceptor makes of a person's share first, in its order: an agent disabled, removed from
 * the organization or from Kazan, or kept below the share's role since its run started, and an agent of a
 * disabled organization, writes nothing in Kazan, neither a share nor a comment; the skip is logged.
 *
 * It runs after the finish commits and on the routine executor, as the other listeners of agent work do: the
 * share reads GitHub, which the finish must not wait for, and the link and the run's end have happened, so a
 * failed share has nothing to roll back. A share that fails is logged at error and reported on the ticket in a
 * comment of the agent, so the team learns that it must share the pull request by hand. An agent that left the
 * organization, or a ticket deleted since, gets no share and no comment; the skip is logged.
 *
 * Once agent work records the pull request as merged into its repository's default branch, it publishes the
 * {@link AgentPullRequestMergedEvent}, and this listener marks every share of that pull request MERGED through
 * {@link PullRequestShareService#markMerged}, after the merge commits and on the same executor. A failure is logged at error and nothing else: the shares
 * belong to the channel, not to one ticket, so there is no ticket to report it on.
 */
@Component
@RequiredArgsConstructor
public class AgentPullRequestShareListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentPullRequestShareListener.class);

    private final PullRequestShareService pullRequestShareService;
    private final PullRequestShareValidator pullRequestShareValidator;
    private final AgentPullRequestReviewerSelector agentPullRequestReviewerSelector;
    private final TicketQueryService ticketQueryService;
    private final BoardMemberQueryService boardMemberQueryService;
    private final CommentService commentService;
    private final UserQueryService userQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final AppAccessQueryService appAccessQueryService;
    private final PullRequestRunLinkQueryService pullRequestRunLinkQueryService;
    private final TransactionTemplate transactionTemplate;
    private final LoggingService loggingService;

    /**
     * Shares the linked pull request, or reports on the ticket why it could not.
     *
     * @param event the committed link of an agent's pull request to its run's ticket
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAgentPullRequestLinked(AgentPullRequestLinkedEvent event) {
        try {
            Optional<User> agent = userQueryService.findAgent(event.organizationId(), event.agentUserId());
            if (agent.isEmpty()) {
                loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, AGENT_SHARE_SKIPPED_AGENT_GONE, event.ticketId(),
                        event.agentUserId());
                return;
            }
            Optional<String> refusal = findAccessRefusal(event.organizationId(), agent.get());
            if (refusal.isPresent()) {
                loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, AGENT_SHARE_SKIPPED_AGENT_NO_ACCESS,
                        event.ticketId(), event.agentUserId(), refusal.get());
                return;
            }
            // The ticket's reviewers and labels load lazily, so they are read inside one transaction.
            Optional<ShareTicket> ticket = transactionTemplate.execute((TransactionStatus status) ->
                    ticketQueryService.findEntityById(event.ticketId()).map(this::toShareTicket));
            if (ticket == null || ticket.isEmpty()) {
                loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, AGENT_SHARE_SKIPPED_TICKET_GONE, event.ticketId(),
                        event.repositoryFullName(), event.number());
                return;
            }
            shareOrReport(event, agent.get(), ticket.get());
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the finish has
            // committed, an async listener has no caller to rethrow to, and the failure could not be put on
            // the ticket either.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, AGENT_SHARE_NOT_HANDLED, failure, event.ticketId(),
                    event.repositoryFullName(), event.number());
        }
    }

    /**
     * Marks the shares of the merged pull request MERGED.
     *
     * @param event the committed merge of an agent's pull request
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAgentPullRequestMerged(AgentPullRequestMergedEvent event) {
        try {
            pullRequestShareService.markMerged(event.organizationId(), event.repositoryFullName(), event.number());
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the merge has committed,
            // an async listener has no caller to rethrow to, and the shares stay as they were for a person to edit.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, AGENT_SHARES_NOT_MARKED_MERGED, failure,
                    event.organizationId(), event.repositoryFullName(), event.number());
        }
    }

    /**
     * Makes the share; when it fails, logs the failure and tells the ticket in the agent's name. A failing
     * comment goes up to the caller, which logs it.
     */
    private void shareOrReport(AgentPullRequestLinkedEvent event, User agent, ShareTicket ticket) {
        try {
            share(event, agent, ticket);
        } catch (RuntimeException failure) {
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, AGENT_SHARE_FAILED, failure, event.ticketId(),
                    event.repositoryFullName(), event.number());
            commentService.createAgentComment(agent, ticket.ticket(), String.format(
                    PullRequestShareConstant.COMMENT_AGENT_SHARE_FAILED, event.repositoryFullName(), event.number(),
                    reasonOf(failure)));
        }
    }

    /**
     * Why the agent may not share in the organization, or empty when it may: the checks
     * {@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor} makes before a person's
     * share reaches the share endpoint, in its order, with the role that endpoint requires.
     */
    private Optional<String> findAccessRefusal(UUID organizationId, User agent) {
        if (agent.getStatus() != UserStatus.ACTIVE) {
            return Optional.of(REASON_USER_NOT_ACTIVE);
        }
        Optional<OrganizationMember> member = organizationMemberQueryService.findMember(organizationId,
                agent.getId());
        if (member.isEmpty() || member.get().getStatus() != OrganizationMemberStatus.ACTIVE) {
            return Optional.of(REASON_MEMBERSHIP_NOT_ACTIVE);
        }
        if (member.get().getOrganization().getStatus() != OrganizationStatus.ACTIVE) {
            return Optional.of(REASON_ORGANIZATION_NOT_ACTIVE);
        }
        if (!member.get().getRole().isAtLeast(OrganizationMemberRole.MEMBER)) {
            return Optional.of(REASON_ROLE_TOO_LOW);
        }
        if (!appAccessQueryService.hasAppAccess(member.get(), App.KAZAN)) {
            return Optional.of(REASON_NO_KAZAN_ACCESS);
        }
        return Optional.empty();
    }

    private void share(AgentPullRequestLinkedEvent event, User agent, ShareTicket ticket) {
        List<UUID> candidateIds = new ArrayList<>(ticket.reviewerIds());
        ticket.membersBySpecialty().values().forEach(candidateIds::addAll);
        // No owner of the agent of a run on the pull request may approve it, so none of them is asked to review.
        pullRequestRunLinkQueryService.findRunLink(event.organizationId(), event.repositoryFullName(), event.number())
                .ifPresent((PullRequestRunLink link) -> candidateIds.removeAll(link.agentOwnerUserIds()));
        Set<UUID> eligibleIds = pullRequestShareValidator.findEligibleReviewerIds(event.organizationId(), agent,
                candidateIds);
        List<UUID> reviewerIds = agentPullRequestReviewerSelector.select(ticket.reviewerIds(), ticket.labelNames(),
                event.fileScope(), ticket.membersBySpecialty(), eligibleIds);
        // The channel is open to every member who may open Kazan, guests included, while the ticket may sit on a
        // board only some of them may read. So the note holds only the key and no related ticket is named: each
        // card links the ticket of the pull request's key only for a reader who may open it.
        PullRequestShareResponse share = pullRequestShareService.createShare(agent, event.organizationId(),
                new PullRequestShareCreateRequest(event.githubRepositoryId(), event.number(),
                        PullRequestShareStatus.IN_REVIEW, ticket.ticket().getKey(), reviewerIds, List.of()));
        loggingService.info(LOG_PREFIX, LogLayer.HANDLER, AGENT_PULL_REQUEST_SHARED, share.id(), event.ticketId(),
                event.repositoryFullName(), event.number(), reviewerIds.size());
    }

    /**
     * Reads what the reviewer choice needs from the ticket and its board: the ticket's reviewers in the order
     * they were added, its label names, and the board's members of each review specialty in the order they
     * joined, so the same ticket always gets the same reviewers.
     */
    private ShareTicket toShareTicket(Ticket ticket) {
        List<UUID> reviewerIds = ticket.getReviewers().stream()
                .sorted(Comparator.comparing(TicketReviewer::getCreatedAt)
                        .thenComparing((TicketReviewer reviewer) -> reviewer.getUser().getId()))
                .map((TicketReviewer reviewer) -> reviewer.getUser().getId())
                .toList();
        List<String> labelNames = ticket.getTicketLabels().stream()
                .map((TicketLabel row) -> row.getLabel().getName())
                .toList();
        Map<BoardMemberSpecialtyType, List<UUID>> membersBySpecialty = new EnumMap<>(BoardMemberSpecialtyType.class);
        for (BoardMemberSpecialtyType specialty : PullRequestShareConstant.AGENT_REVIEW_SPECIALTIES) {
            membersBySpecialty.put(specialty, boardMemberQueryService
                    .findMembersByBoardIdAndSpecialty(ticket.getBoard().getId(), specialty).stream()
                    .sorted(Comparator.comparing(BoardMember::getCreatedAt)
                            .thenComparing((BoardMember member) -> member.getUser().getId()))
                    .map((BoardMember member) -> member.getUser().getId())
                    .toList());
        }
        return new ShareTicket(ticket, reviewerIds, labelNames, membersBySpecialty);
    }

    /**
     * The reason a comment gives for a failed share: a refusal's message and code, which say what to fix, or
     * a plain sentence for anything else, whose details stay in the server log.
     */
    private static String reasonOf(RuntimeException failure) {
        if (failure instanceof ApplicationException refusal) {
            return String.format(PullRequestShareConstant.AGENT_SHARE_FAILURE_REASON, refusal.getErrorMessage(),
                    refusal.getErrorCode());
        }
        return PullRequestShareConstant.AGENT_SHARE_FAILURE_UNEXPECTED;
    }

    /**
     * The ticket of a share with what the reviewer choice reads from it and its board.
     */
    private record ShareTicket(Ticket ticket, List<UUID> reviewerIds, List<String> labelNames,
                               Map<BoardMemberSpecialtyType, List<UUID>> membersBySpecialty) {
    }
}
