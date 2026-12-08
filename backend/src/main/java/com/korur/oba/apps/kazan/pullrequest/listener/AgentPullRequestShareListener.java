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
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.event.AgentPullRequestLinkedEvent;
import com.korur.oba.shrine.agent.event.AgentPullRequestMergedEvent;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Shares the pull request an agent's BUILD run opened in the organization's pull requests channel, in the
 * agent's name, with status IN_REVIEW, the ticket's key as note and reviewers chosen by
 * {@link AgentPullRequestReviewerSelector}. Agent work publishes the {@link AgentPullRequestLinkedEvent} when
 * the run's finish links the pull request; this listener makes the share through
 * {@link PullRequestShareService#createShare}, with every check that method makes of a person's share.
 *
 * The server makes the share, so no request passes
 * {@link com.korur.oba.dojo.security.interceptor.RequiredUserAccessInterceptor} for it.
 * {@link PullRequestShareValidator#ensureAgentMayShare} makes the checks that interceptor makes of a person's
 * share first, in its order: an agent disabled, removed from the organization or from Kazan, or kept below the
 * share's role since its run started, and an agent of a disabled organization, writes nothing in Kazan, neither
 * a share nor a comment; the skip is logged.
 *
 * It runs after the finish commits and on the routine executor, as the other listeners of agent work do: the
 * share reads GitHub, which the finish must not wait for, and the link and the run's end have happened, so a
 * failed share has nothing to roll back. A share that fails is logged at error and reported on the ticket in a
 * comment of the agent, so the team learns that it must share the pull request by hand. A ticket deleted since
 * gets no share and no comment; the skip is logged.
 *
 * Once agent work records the pull request as merged into its repository's default branch, it publishes the
 * {@link AgentPullRequestMergedEvent}, and this listener marks every share of that pull request MERGED through
 * {@link PullRequestShareService#markMerged}, after the merge commits and on the same executor. A failure is
 * logged at error and nothing else: the shares belong to the channel, not to one ticket, so there is no ticket
 * to report it on.
 */
@Component
@RequiredArgsConstructor
public class AgentPullRequestShareListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AgentPullRequestShareListener.class);

    /**
     * The ticket's reviewers in the order they were added, and by user among those added at the same moment, so
     * the same ticket always gets the same reviewers.
     */
    private static final Comparator<TicketReviewer> TICKET_REVIEWERS_IN_THE_ORDER_ADDED =
            Comparator.comparing(TicketReviewer::getCreatedAt)
                    .thenComparing((TicketReviewer reviewer) -> reviewer.getUser().getId());

    /**
     * The board's members in the order they joined, and by user among those who joined at the same moment.
     */
    private static final Comparator<BoardMember> BOARD_MEMBERS_IN_THE_ORDER_JOINED =
            Comparator.comparing(BoardMember::getCreatedAt)
                    .thenComparing((BoardMember member) -> member.getUser().getId());

    private final PullRequestShareService pullRequestShareService;
    private final PullRequestShareValidator pullRequestShareValidator;
    private final AgentPullRequestReviewerSelector agentPullRequestReviewerSelector;
    private final TicketQueryService ticketQueryService;
    private final BoardMemberQueryService boardMemberQueryService;
    private final CommentService commentService;
    private final PullRequestRunLinkQueryService pullRequestRunLinkQueryService;
    private final TransactionTemplate transactionTemplate;
    private final LoggingService loggingService;

    /**
     * Shares the linked pull request, or reports on the ticket why it could not. An agent that may no longer
     * share, and a ticket deleted since the link, are skipped: logged at warn, with nothing written.
     *
     * @param event the committed link of an agent's pull request to its run's ticket
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAgentPullRequestLinked(AgentPullRequestLinkedEvent event) {
        try {
            // Record which pull request the agent asks to share and for which ticket, to trace what follows.
            loggingService.info(LOG_PREFIX, LogLayer.HANDLER, AGENT_PULL_REQUEST_SHARING, event.ticketId(),
                    event.agentUserId(), event.repositoryFullName(), event.number());
            // The share is made in the agent's name, so the agent must pass every check a person's share passes.
            User agent = pullRequestShareValidator.ensureAgentMayShare(event.organizationId(), event.agentUserId());
            // Read what the reviewer choice needs from the ticket and its board; a deleted ticket gets no share.
            ShareTicket ticket = findShareTicket(event.ticketId());
            // Share the pull request in the agent's name, or tell the ticket why the share failed.
            boolean shared = shareOrReportTheFailure(event, agent, ticket);
            // Record whether the pull request was shared or its failure reported on the ticket.
            loggingService.info(LOG_PREFIX, LogLayer.HANDLER, AGENT_PULL_REQUEST_SHARE_HANDLED, event.ticketId(),
                    event.repositoryFullName(), event.number(), shared);
        } catch (ForbiddenException agentMayNotShare) {
            // rule-10-no-op -- reason: an agent that may no longer share writes nothing in Kazan, as a refused
            // person could not; the validator logged why, and an async listener has no caller to rethrow to.
            loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, AGENT_SHARE_SKIPPED_AGENT_MAY_NOT_SHARE,
                    event.ticketId(), event.agentUserId());
        } catch (NotFoundException ticketGone) {
            // rule-10-no-op -- reason: a ticket deleted since the link has no share to make and no comment to
            // take; an async listener has no caller to rethrow to.
            loggingService.warn(LOG_PREFIX, LogLayer.HANDLER, AGENT_SHARE_SKIPPED_TICKET_GONE, event.ticketId(),
                    event.repositoryFullName(), event.number());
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
            // The work is in, so no share of the pull request asks for a review any longer.
            pullRequestShareService.markMerged(event.organizationId(), event.repositoryFullName(), event.number());
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the merge has committed,
            // an async listener has no caller to rethrow to, and the shares stay as they were for a person to edit.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, AGENT_SHARES_NOT_MARKED_MERGED, failure,
                    event.organizationId(), event.repositoryFullName(), event.number());
        }
    }

    /**
     * Reads what the reviewer choice needs from the ticket and its board. The ticket's reviewers and labels load
     * lazily, so they are read inside one transaction.
     *
     * @throws NotFoundException NOT_TICKET_FOUND when the ticket was deleted since the run linked it
     */
    private ShareTicket findShareTicket(UUID ticketId) {
        return transactionTemplate.execute((TransactionStatus _) ->
                buildShareTicket(ticketQueryService.getEntityById(ticketId)));
    }

    /**
     * Makes the share; when it fails, logs the failure and tells the ticket in the agent's name. The share is its
     * own failure boundary within the caller's: a refused share may itself be a not-found or forbidden refusal,
     * and it must reach the ticket instead of passing for a skipped agent or ticket. A failing comment goes up to
     * the caller, which logs it.
     *
     * @return true when the pull request was shared; false when its failure was reported on the ticket
     */
    private boolean shareOrReportTheFailure(AgentPullRequestLinkedEvent event, User agent, ShareTicket ticket) {
        try {
            sharePullRequestForReview(event, agent, ticket);
            return true;
        } catch (RuntimeException failure) {
            // Logged at error for the alerting, and put on the ticket so the team shares the pull request by hand.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, AGENT_SHARE_FAILED, failure, event.ticketId(),
                    event.repositoryFullName(), event.number());
            commentService.createAgentComment(agent, ticket.ticket(), String.format(
                    PullRequestShareConstant.COMMENT_AGENT_SHARE_FAILED, event.repositoryFullName(), event.number(),
                    buildFailureReason(failure)));
            return false;
        }
    }

    /**
     * Shares the pull request in the agent's name with status IN_REVIEW, the ticket's key as note and the
     * reviewers the ticket and its board call for. The share service logs the share it creates.
     */
    private void sharePullRequestForReview(AgentPullRequestLinkedEvent event, User agent, ShareTicket ticket) {
        List<UUID> possibleReviewers = findPossibleReviewers(event, ticket);
        Set<UUID> reviewersWhoMayReview = pullRequestShareValidator.findEligibleReviewers(event.organizationId(),
                agent, possibleReviewers);
        List<UUID> chosenReviewers = agentPullRequestReviewerSelector.selectReviewers(ticket.ticketReviewers(),
                ticket.labelNames(), event.fileScope(), ticket.membersBySpecialty(), reviewersWhoMayReview);
        // The channel is open to every member who may open Kazan, guests included, while the ticket may sit on a
        // board only some of them may read. So the note holds only the key and no related ticket is named: each
        // card links the ticket of the pull request's key only for a reader who may open it.
        pullRequestShareService.createShare(agent, event.organizationId(),
                new PullRequestShareCreateRequest(event.githubRepositoryId(), event.number(),
                        PullRequestShareStatus.IN_REVIEW, ticket.ticket().getKey(), chosenReviewers, List.of()));
    }

    /**
     * The users who might review: the ticket's reviewers, then the board's members of each review specialty,
     * without the owners of the agent of a run on the pull request.
     */
    private List<UUID> findPossibleReviewers(AgentPullRequestLinkedEvent event, ShareTicket ticket) {
        List<UUID> possibleReviewers = new ArrayList<>(ticket.ticketReviewers());
        // Add the board's members of every review specialty after the ticket's own reviewers.
        for (List<UUID> specialists : ticket.membersBySpecialty().values()) {
            possibleReviewers.addAll(specialists);
        }
        PullRequestRunLink runLink = pullRequestRunLinkQueryService.findRunLink(event.organizationId(),
                event.repositoryFullName(), event.number()).orElse(null);
        // No owner of the agent of a run on the pull request may approve it, so none of them is asked to review.
        if (runLink != null) {
            possibleReviewers.removeAll(runLink.agentOwnerUserIds());
        }
        return possibleReviewers;
    }

    /**
     * What the reviewer choice reads from the ticket and its board: the ticket's reviewers in the order they were
     * added, its label names, and the board's members of each review specialty in the order they joined, so the
     * same ticket always gets the same reviewers.
     */
    private ShareTicket buildShareTicket(Ticket ticket) {
        List<UUID> ticketReviewers = selectTicketReviewersInTheOrderAdded(ticket);
        List<String> labelNames = selectLabelNames(ticket);
        Map<BoardMemberSpecialtyType, List<UUID>> membersBySpecialty =
                findBoardMembersInEachReviewSpecialty(ticket.getBoard().getId());
        return new ShareTicket(ticket, ticketReviewers, labelNames, membersBySpecialty);
    }

    /**
     * The ticket's reviewers in the order they were added.
     */
    private static List<UUID> selectTicketReviewersInTheOrderAdded(Ticket ticket) {
        List<TicketReviewer> reviewersInTheOrderAdded = new ArrayList<>(ticket.getReviewers());
        reviewersInTheOrderAdded.sort(TICKET_REVIEWERS_IN_THE_ORDER_ADDED);
        List<UUID> ticketReviewers = new ArrayList<>();
        // Note every reviewer of the ticket, in that order.
        for (TicketReviewer reviewer : reviewersInTheOrderAdded) {
            ticketReviewers.add(reviewer.getUser().getId());
        }
        return ticketReviewers;
    }

    /**
     * The names of the ticket's labels.
     */
    private static List<String> selectLabelNames(Ticket ticket) {
        List<String> labelNames = new ArrayList<>();
        // Note the name of every label on the ticket.
        for (TicketLabel ticketLabel : ticket.getTicketLabels()) {
            labelNames.add(ticketLabel.getLabel().getName());
        }
        return labelNames;
    }

    /**
     * The board's members of each review specialty, in the order they joined.
     */
    private Map<BoardMemberSpecialtyType, List<UUID>> findBoardMembersInEachReviewSpecialty(UUID boardId) {
        Map<BoardMemberSpecialtyType, List<UUID>> membersBySpecialty = new EnumMap<>(BoardMemberSpecialtyType.class);
        // Read the members of every review specialty, in the fixed order of the specialties.
        for (BoardMemberSpecialtyType specialty : PullRequestShareConstant.AGENT_REVIEW_SPECIALTIES) {
            membersBySpecialty.put(specialty, selectUsersInTheOrderJoined(
                    boardMemberQueryService.findMembersByBoardIdAndSpecialty(boardId, specialty)));
        }
        return membersBySpecialty;
    }

    /**
     * The users of the board members, in the order the members joined.
     */
    private static List<UUID> selectUsersInTheOrderJoined(List<BoardMember> members) {
        List<BoardMember> membersInTheOrderJoined = new ArrayList<>(members);
        membersInTheOrderJoined.sort(BOARD_MEMBERS_IN_THE_ORDER_JOINED);
        List<UUID> users = new ArrayList<>();
        // Note the user of every member, in that order.
        for (BoardMember member : membersInTheOrderJoined) {
            users.add(member.getUser().getId());
        }
        return users;
    }

    /**
     * The reason a comment gives for a failed share: a refusal's message and code, which say what to fix, or
     * a plain sentence for anything else, whose details stay in the server log.
     */
    private static String buildFailureReason(RuntimeException failure) {
        // A refusal says what to fix; any other failure keeps its details out of the ticket.
        if (failure instanceof ApplicationException refusal) {
            return String.format(PullRequestShareConstant.AGENT_SHARE_FAILURE_REASON, refusal.getErrorMessage(),
                    refusal.getErrorCode());
        }
        return PullRequestShareConstant.AGENT_SHARE_FAILURE_UNEXPECTED;
    }

    /**
     * The ticket of a share with what the reviewer choice reads from it and its board.
     */
    private record ShareTicket(Ticket ticket, List<UUID> ticketReviewers, List<String> labelNames,
                               Map<BoardMemberSpecialtyType, List<UUID>> membersBySpecialty) {
    }
}
