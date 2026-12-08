package com.korur.oba.apps.kazan.pullrequest.listener;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.entity.BoardMember;
import com.korur.oba.apps.kazan.board.enums.BoardMemberSpecialtyType;
import com.korur.oba.apps.kazan.board.service.BoardMemberQueryService;
import com.korur.oba.apps.kazan.comment.service.CommentService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.label.entity.Label;
import com.korur.oba.apps.kazan.pullrequest.dto.request.PullRequestShareCreateRequest;
import com.korur.oba.apps.kazan.pullrequest.enums.PullRequestShareStatus;
import com.korur.oba.apps.kazan.pullrequest.helper.AgentPullRequestReviewerSelector;
import com.korur.oba.apps.kazan.pullrequest.mock_data.PullRequestMocks;
import com.korur.oba.apps.kazan.pullrequest.service.PullRequestShareService;
import com.korur.oba.apps.kazan.pullrequest.validator.PullRequestShareValidator;
import com.korur.oba.apps.kazan.pullrequestapproval.dto.PullRequestRunLink;
import com.korur.oba.apps.kazan.pullrequestapproval.service.PullRequestRunLinkQueryService;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketLabel;
import com.korur.oba.apps.kazan.ticket.entity.TicketReviewer;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.connect.github.exception.ExceptionDomainGithubError;
import com.korur.oba.connect.github.exception.GithubRateLimitedException;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.event.AgentPullRequestLinkedEvent;
import com.korur.oba.shrine.agent.event.AgentPullRequestMergedEvent;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Covers the share Kazan makes for an agent's linked pull request: the request it sends as the agent, the
 * reviewers it asks and leaves out, the comment that reports a refused or failed share on the ticket, the skip when
 * the agent may no longer share or the ticket is gone, and the unexpected errors that leave the listener; and the
 * marking of the shares once the pull request merged.
 */
@ExtendWith(MockitoExtension.class)
class AgentPullRequestShareListenerUnitTest {

    private static final String REPOSITORY = "acme/fabrikam";
    private static final long GITHUB_REPOSITORY_ID = 812345678L;
    private static final int NUMBER = 42;

    @Mock
    private PullRequestShareService pullRequestShareService;
    @Mock
    private PullRequestShareValidator pullRequestShareValidator;
    @Mock
    private TicketQueryService ticketQueryService;
    @Mock
    private BoardMemberQueryService boardMemberQueryService;
    @Mock
    private CommentService commentService;
    @Mock
    private PullRequestRunLinkQueryService pullRequestRunLinkQueryService;
    @Mock
    private PlatformTransactionManager transactionManager;
    @Mock
    private LoggingService loggingService;

    private AgentPullRequestShareListener listener;

    private final UUID organizationId = UUID.randomUUID();
    private final User agent = PullRequestMocks.user("Build", "Agent");
    private final User ticketReviewer = PullRequestMocks.user("Alan", "Turing");
    private final User backendMember = PullRequestMocks.user("Grace", "Hopper");
    private final Board board = Board.builder().build();
    private final Ticket ticket = Ticket.builder().key("ACME-7").title("Add the export").build();
    private AgentPullRequestLinkedEvent event;

    @BeforeEach
    void setUp() {
        listener = new AgentPullRequestShareListener(pullRequestShareService, pullRequestShareValidator,
                new AgentPullRequestReviewerSelector(), ticketQueryService, boardMemberQueryService, commentService,
                pullRequestRunLinkQueryService, new TransactionTemplate(transactionManager), loggingService);
        board.setId(UUID.randomUUID());
        ticket.setId(UUID.randomUUID());
        ticket.setBoard(board);
        event = new AgentPullRequestLinkedEvent(organizationId, agent.getId(), ticket.getId(), REPOSITORY,
                GITHUB_REPOSITORY_ID, NUMBER, List.of("backend/src/main/java/App.java"));
        lenient().when(pullRequestShareValidator.ensureAgentMayShare(organizationId, agent.getId())).thenReturn(agent);
        lenient().when(pullRequestRunLinkQueryService.findRunLink(organizationId, REPOSITORY, NUMBER))
                .thenReturn(Optional.empty());
        lenient().when(ticketQueryService.getEntityById(ticket.getId())).thenReturn(ticket);
        lenient().when(boardMemberQueryService.findMembersByBoardIdAndSpecialty(eq(board.getId()), any()))
                .thenReturn(List.of());
        lenient().when(boardMemberQueryService.findMembersByBoardIdAndSpecialty(board.getId(),
                        BoardMemberSpecialtyType.BACKEND_DEVELOPER))
                .thenReturn(List.of(BoardMember.builder().board(board).user(backendMember)
                        .createdAt(Instant.parse("2026-11-01T08:00:00Z")).build()));
    }

    private TicketReviewer aTicketReviewer(User user, String addedAt) {
        return TicketReviewer.builder().ticket(ticket).user(user).createdAt(Instant.parse(addedAt)).build();
    }

    @Nested
    @DisplayName("Sharing the pull request an agent's run linked to its ticket")
    class OnAgentPullRequestLinked {

        @Test
        @DisplayName("The pull request is shared in the agent's name, IN_REVIEW, with only the ticket's key as note "
                + "and no related ticket")
        void pullRequestLinked_isSharedInTheAgentsNameWithTheKeyAsNote() {
            // Arrange
            // The ticket has no reviewers and only a label that names no kind of work, so the backend file decides.
            ticket.getTicketLabels().add(TicketLabel.builder().ticket(ticket)
                    .label(Label.builder().name("bug").build()).build());
            // The board's backend developer may review.
            when(pullRequestShareValidator.findEligibleReviewers(organizationId, agent,
                    List.of(backendMember.getId()))).thenReturn(Set.of(backendMember.getId()));

            // Act: the agent's run links its pull request.
            listener.onAgentPullRequestLinked(event);

            // Assert
            // The share is made as the agent, IN_REVIEW, with the key as note, the backend developer and no ticket.
            ArgumentCaptor<PullRequestShareCreateRequest> request =
                    ArgumentCaptor.forClass(PullRequestShareCreateRequest.class);
            verify(pullRequestShareService).createShare(eq(agent), eq(organizationId), request.capture());
            assertThat(request.getValue()).isEqualTo(new PullRequestShareCreateRequest(GITHUB_REPOSITORY_ID, NUMBER,
                    PullRequestShareStatus.IN_REVIEW, "ACME-7", List.of(backendMember.getId()), List.of()));
            // Nothing is reported on the ticket.
            verifyNoInteractions(commentService);
        }

        @Test
        @DisplayName("The ticket's own reviewers are asked to review, ahead of the board's specialists")
        void ticketHasReviewers_theTicketsReviewersAreAsked() {
            // Arrange
            // The ticket has a reviewer, and both the reviewer and the board's backend developer may review.
            ticket.getReviewers().add(aTicketReviewer(ticketReviewer, "2026-11-02T08:00:00Z"));
            when(pullRequestShareValidator.findEligibleReviewers(organizationId, agent,
                    List.of(ticketReviewer.getId(), backendMember.getId())))
                    .thenReturn(Set.of(ticketReviewer.getId(), backendMember.getId()));

            // Act: the agent's run links its pull request.
            listener.onAgentPullRequestLinked(event);

            // Assert: only the ticket's reviewer is asked.
            ArgumentCaptor<PullRequestShareCreateRequest> request =
                    ArgumentCaptor.forClass(PullRequestShareCreateRequest.class);
            verify(pullRequestShareService).createShare(eq(agent), eq(organizationId), request.capture());
            assertThat(request.getValue().reviewerIds()).containsExactly(ticketReviewer.getId());
        }

        @Test
        @DisplayName("The ticket's reviewers are asked in the order they were added to the ticket")
        void ticketReviewersAddedAtDifferentTimes_areAskedInTheOrderAdded() {
            // Arrange
            // The ticket's first reviewer was added after the second one; both may review.
            User earlierReviewer = PullRequestMocks.user("Ada", "Lovelace");
            ticket.getReviewers().add(aTicketReviewer(ticketReviewer, "2026-11-03T08:00:00Z"));
            ticket.getReviewers().add(aTicketReviewer(earlierReviewer, "2026-11-02T08:00:00Z"));
            when(pullRequestShareValidator.findEligibleReviewers(organizationId, agent,
                    List.of(earlierReviewer.getId(), ticketReviewer.getId(), backendMember.getId())))
                    .thenReturn(Set.of(earlierReviewer.getId(), ticketReviewer.getId(), backendMember.getId()));

            // Act: the agent's run links its pull request.
            listener.onAgentPullRequestLinked(event);

            // Assert: the reviewer added first is asked first.
            ArgumentCaptor<PullRequestShareCreateRequest> request =
                    ArgumentCaptor.forClass(PullRequestShareCreateRequest.class);
            verify(pullRequestShareService).createShare(eq(agent), eq(organizationId), request.capture());
            assertThat(request.getValue().reviewerIds()).containsExactly(earlierReviewer.getId(), ticketReviewer.getId());
        }

        @Test
        @DisplayName("An owner of the agent of a run on the pull request is never asked to review it")
        void ticketReviewerOwnsTheAgent_isLeftOutOfTheReviewers() {
            // Arrange
            // The ticket's reviewer owns the agent of a run on the pull request.
            ticket.getReviewers().add(aTicketReviewer(ticketReviewer, "2026-11-02T08:00:00Z"));
            when(pullRequestRunLinkQueryService.findRunLink(organizationId, REPOSITORY, NUMBER))
                    .thenReturn(Optional.of(new PullRequestRunLink(ticket.getId(), "ACME-7",
                            Set.of(ticketReviewer.getId()))));
            // Of the rest, the board's backend developer may review.
            when(pullRequestShareValidator.findEligibleReviewers(organizationId, agent,
                    List.of(backendMember.getId()))).thenReturn(Set.of(backendMember.getId()));

            // Act: the agent's run links its pull request.
            listener.onAgentPullRequestLinked(event);

            // Assert: the backend developer is asked instead of the owner.
            ArgumentCaptor<PullRequestShareCreateRequest> request =
                    ArgumentCaptor.forClass(PullRequestShareCreateRequest.class);
            verify(pullRequestShareService).createShare(eq(agent), eq(organizationId), request.capture());
            assertThat(request.getValue().reviewerIds()).containsExactly(backendMember.getId());
        }

        @Test
        @DisplayName("A refused share is reported on the ticket in the agent's name, with the refusal's message "
                + "and code")
        void shareRefused_isReportedOnTheTicketWithTheReason() {
            // Arrange
            // GitHub does not know the pull request, so the share is refused.
            when(pullRequestShareService.createShare(eq(agent), eq(organizationId), any()))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_GITHUB_PULL_REQUEST_FOUND,
                            Map.of("number", NUMBER)));

            // Act: the agent's run links its pull request.
            listener.onAgentPullRequestLinked(event);

            // Assert: the agent comments the refusal on the ticket.
            verify(commentService).createAgentComment(agent, ticket, "The pull request acme/fabrikam#42 could not be "
                    + "shared in the pull requests channel: Pull request not found on GitHub. (KAZ_NOT_018)");
        }

        @Test
        @DisplayName("A share that fails at GitHub is reported on the ticket in the agent's name, with the error's "
                + "message and code")
        void shareFailsAtGithub_isReportedOnTheTicketWithTheReason() {
            // Arrange
            // GitHub is limiting the App's requests, so the share cannot read the pull request.
            when(pullRequestShareService.createShare(eq(agent), eq(organizationId), any()))
                    .thenThrow(new GithubRateLimitedException(ExceptionDomainGithubError.UPS_GITHUB_RATE_LIMITED));

            // Act: the agent's run links its pull request.
            listener.onAgentPullRequestLinked(event);

            // Assert: the agent comments GitHub's limit on the ticket.
            verify(commentService).createAgentComment(agent, ticket, "The pull request acme/fabrikam#42 could not be "
                    + "shared in the pull requests channel: GitHub is limiting requests from the GitHub App. Wait a "
                    + "minute and try again. (GHB_UPS_003)");
        }

        @Test
        @DisplayName("An unexpected error of the share leaves the listener, and nothing is commented on the ticket")
        void unexpectedShareError_leavesTheListenerWithoutAComment() {
            // Arrange
            // The share fails for a reason that is neither a refusal nor a GitHub failure.
            when(pullRequestShareService.createShare(eq(agent), eq(organizationId), any()))
                    .thenThrow(new IllegalStateException("connection reset"));

            // Act: the agent's run links its pull request.
            IllegalStateException escaped = assertThrows(IllegalStateException.class,
                    () -> listener.onAgentPullRequestLinked(event));

            // Assert
            // The error leaves the listener as it was thrown.
            assertThat(escaped).hasMessage("connection reset");
            // Nothing is commented on the ticket.
            verifyNoInteractions(commentService);
        }

        @Test
        @DisplayName("An unexpected error while reading the ticket leaves the listener, with no share and no comment")
        void unexpectedTicketReadError_leavesTheListenerWithoutAShareOrComment() {
            // Arrange
            // Reading the ticket fails for a reason other than the ticket being gone.
            when(ticketQueryService.getEntityById(ticket.getId()))
                    .thenThrow(new IllegalStateException("database unavailable"));

            // Act: the agent's run links its pull request.
            IllegalStateException escaped = assertThrows(IllegalStateException.class,
                    () -> listener.onAgentPullRequestLinked(event));

            // Assert
            // The error leaves the listener as it was thrown.
            assertThat(escaped).hasMessage("database unavailable");
            // No share is made and nothing is commented.
            verifyNoInteractions(pullRequestShareService);
            verifyNoInteractions(commentService);
        }

        @Test
        @DisplayName("An agent that may no longer share in the organization writes nothing, and its ticket is not "
                + "read")
        void agentMayNotShare_writesNothing() {
            // Arrange
            // The agent fails one of the checks a person's share passes.
            when(pullRequestShareValidator.ensureAgentMayShare(organizationId, agent.getId()))
                    .thenThrow(new ForbiddenException(ExceptionSecurityError.FORBIDDEN,
                            Map.of("userId", agent.getId())));

            // Act: the agent's run links its pull request.
            listener.onAgentPullRequestLinked(event);

            // Assert
            // No share is made and nothing is commented.
            verify(pullRequestShareService, never()).createShare(any(), any(), any());
            verify(commentService, never()).createAgentComment(any(), any(), anyString());
            // The ticket is not read.
            verifyNoInteractions(ticketQueryService);
        }

        @Test
        @DisplayName("A ticket deleted since the link gets no share and no comment")
        void ticketDeletedSinceTheLink_writesNothing() {
            // Arrange
            // The ticket was deleted after the run linked the pull request.
            when(ticketQueryService.getEntityById(ticket.getId()))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_TICKET_FOUND));

            // Act: the agent's run links its pull request.
            listener.onAgentPullRequestLinked(event);

            // Assert: no share is made and nothing is commented.
            verify(pullRequestShareService, never()).createShare(any(), any(), any());
            verify(commentService, never()).createAgentComment(any(), any(), anyString());
        }
    }

    @Nested
    @DisplayName("Marking the shares of a merged agent pull request")
    class OnAgentPullRequestMerged {

        @Test
        @DisplayName("Every share of the merged pull request is marked MERGED, for the organization, repository and "
                + "number of the merge")
        void pullRequestMerged_itsSharesAreMarkedMerged() {
            // Act: the agent's pull request is merged.
            listener.onAgentPullRequestMerged(new AgentPullRequestMergedEvent(organizationId, REPOSITORY, NUMBER));

            // Assert: the shares of that pull request are marked MERGED.
            verify(pullRequestShareService).markMerged(organizationId, REPOSITORY, NUMBER);
        }

        @Test
        @DisplayName("A failure to mark the shares leaves the listener, for Spring's async handler to log")
        void markingFails_theErrorLeavesTheListener() {
            // Arrange: marking the shares fails.
            doThrow(new IllegalStateException("database unavailable"))
                    .when(pullRequestShareService).markMerged(organizationId, REPOSITORY, NUMBER);

            // Act: the agent's pull request is merged.
            IllegalStateException escaped = assertThrows(IllegalStateException.class,
                    () -> listener.onAgentPullRequestMerged(
                            new AgentPullRequestMergedEvent(organizationId, REPOSITORY, NUMBER)));

            // Assert: the error leaves the listener as it was thrown.
            assertThat(escaped).hasMessage("database unavailable");
        }
    }
}
