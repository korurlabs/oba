package com.korur.oba.apps.kazan.pullrequest.listener;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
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
import com.korur.oba.apps.kazan.pullrequest.constant.listener.AgentPullRequestShareListenerLogConstant;
import com.korur.oba.apps.kazan.pullrequest.dto.request.PullRequestShareCreateRequest;
import com.korur.oba.apps.kazan.pullrequest.dto.response.PullRequestShareResponse;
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
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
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
import com.korur.oba.shrine.organization.entity.Organization;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Covers the share Kazan makes for an agent's linked pull request: the request it sends as the agent, the
 * reviewers it leaves out, the comment that reports a failed share on the ticket, and the skip when the agent
 * left the organization or fails one of the access checks a person's share passes.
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
    private UserQueryService userQueryService;
    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;
    @Mock
    private AppAccessQueryService appAccessQueryService;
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
    private final Organization organization = Organization.builder().status(OrganizationStatus.ACTIVE).build();
    private final OrganizationMember membership = OrganizationMember.builder().organization(organization)
            .user(agent).role(OrganizationMemberRole.MEMBER).status(OrganizationMemberStatus.ACTIVE).build();
    private AgentPullRequestLinkedEvent event;

    @BeforeEach
    void setUp() {
        listener = new AgentPullRequestShareListener(pullRequestShareService, pullRequestShareValidator,
                new AgentPullRequestReviewerSelector(), ticketQueryService, boardMemberQueryService, commentService,
                userQueryService, organizationMemberQueryService, appAccessQueryService, pullRequestRunLinkQueryService,
                new TransactionTemplate(transactionManager), loggingService);
        agent.setStatus(UserStatus.ACTIVE);
        organization.setId(organizationId);
        board.setId(UUID.randomUUID());
        ticket.setId(UUID.randomUUID());
        ticket.setBoard(board);
        event = new AgentPullRequestLinkedEvent(organizationId, agent.getId(), ticket.getId(), REPOSITORY,
                GITHUB_REPOSITORY_ID, NUMBER, List.of("backend/src/main/java/App.java"));
        lenient().when(userQueryService.findAgent(organizationId, agent.getId())).thenReturn(Optional.of(agent));
        lenient().when(organizationMemberQueryService.findMember(organizationId, agent.getId()))
                .thenReturn(Optional.of(membership));
        lenient().when(appAccessQueryService.hasAppAccess(membership, App.KAZAN)).thenReturn(true);
        lenient().when(pullRequestRunLinkQueryService.findRunLink(organizationId, REPOSITORY, NUMBER))
                .thenReturn(Optional.empty());
        lenient().when(ticketQueryService.findEntityById(ticket.getId())).thenReturn(Optional.of(ticket));
        lenient().when(boardMemberQueryService.findMembersByBoardIdAndSpecialty(eq(board.getId()), any()))
                .thenReturn(List.of());
        lenient().when(boardMemberQueryService.findMembersByBoardIdAndSpecialty(board.getId(),
                        BoardMemberSpecialtyType.BACKEND_DEVELOPER))
                .thenReturn(List.of(BoardMember.builder().board(board).user(backendMember)
                        .createdAt(Instant.parse("2026-11-01T08:00:00Z")).build()));
    }

    @Test
    void onAgentPullRequestLinked_ticketWithoutReviewers_sharesAsTheAgentWithTheKeyAsNoteAndNoRelatedTicket() {
        // Arrange
        ticket.getTicketLabels().add(TicketLabel.builder().ticket(ticket).label(Label.builder().name("bug").build())
                .build());
        when(pullRequestShareValidator.findEligibleReviewerIds(organizationId, agent, List.of(backendMember.getId())))
                .thenReturn(Set.of(backendMember.getId()));
        when(pullRequestShareService.createShare(eq(agent), eq(organizationId), any()))
                .thenReturn(PullRequestMocks.shareResponse(UUID.randomUUID(), agent, List.of()));

        // Act
        listener.onAgentPullRequestLinked(event);

        // Assert
        ArgumentCaptor<PullRequestShareCreateRequest> request = ArgumentCaptor.forClass(PullRequestShareCreateRequest.class);
        verify(pullRequestShareService).createShare(eq(agent), eq(organizationId), request.capture());
        assertThat(request.getValue()).isEqualTo(new PullRequestShareCreateRequest(GITHUB_REPOSITORY_ID, NUMBER,
                PullRequestShareStatus.IN_REVIEW, "ACME-7", List.of(backendMember.getId()), List.of()));
        verifyNoInteractions(commentService);
    }

    @Test
    void onAgentPullRequestLinked_ticketHasReviewers_sharesWithTheTicketsReviewers() {
        // Arrange
        ticket.getReviewers().add(TicketReviewer.builder().ticket(ticket).user(ticketReviewer)
                .createdAt(Instant.parse("2026-11-02T08:00:00Z")).build());
        when(pullRequestShareValidator.findEligibleReviewerIds(organizationId, agent,
                List.of(ticketReviewer.getId(), backendMember.getId())))
                .thenReturn(Set.of(ticketReviewer.getId(), backendMember.getId()));
        when(pullRequestShareService.createShare(eq(agent), eq(organizationId), any()))
                .thenReturn(PullRequestMocks.shareResponse(UUID.randomUUID(), agent, List.of()));

        // Act
        listener.onAgentPullRequestLinked(event);

        // Assert
        ArgumentCaptor<PullRequestShareCreateRequest> request = ArgumentCaptor.forClass(PullRequestShareCreateRequest.class);
        verify(pullRequestShareService).createShare(eq(agent), eq(organizationId), request.capture());
        assertThat(request.getValue().reviewerIds()).containsExactly(ticketReviewer.getId());
    }

    @Test
    void onAgentPullRequestLinked_ticketReviewerOwnsTheAgent_leavesTheOwnerOutOfTheReviewers() {
        // Arrange
        ticket.getReviewers().add(TicketReviewer.builder().ticket(ticket).user(ticketReviewer)
                .createdAt(Instant.parse("2026-11-02T08:00:00Z")).build());
        when(pullRequestRunLinkQueryService.findRunLink(organizationId, REPOSITORY, NUMBER))
                .thenReturn(Optional.of(new PullRequestRunLink(ticket.getId(), "ACME-7",
                        Set.of(ticketReviewer.getId()))));
        when(pullRequestShareValidator.findEligibleReviewerIds(organizationId, agent, List.of(backendMember.getId())))
                .thenReturn(Set.of(backendMember.getId()));
        when(pullRequestShareService.createShare(eq(agent), eq(organizationId), any()))
                .thenReturn(PullRequestMocks.shareResponse(UUID.randomUUID(), agent, List.of()));

        // Act
        listener.onAgentPullRequestLinked(event);

        // Assert
        ArgumentCaptor<PullRequestShareCreateRequest> request = ArgumentCaptor.forClass(PullRequestShareCreateRequest.class);
        verify(pullRequestShareService).createShare(eq(agent), eq(organizationId), request.capture());
        assertThat(request.getValue().reviewerIds()).containsExactly(backendMember.getId());
    }

    @Test
    void onAgentPullRequestLinked_shareRefused_commentsTheReasonOnTheTicketAsTheAgent() {
        // Arrange
        when(pullRequestShareService.createShare(eq(agent), eq(organizationId), any()))
                .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_GITHUB_PULL_REQUEST_FOUND,
                        Map.of("number", NUMBER)));

        // Act
        listener.onAgentPullRequestLinked(event);

        // Assert
        verify(commentService).createAgentComment(agent, ticket, "The pull request acme/fabrikam#42 could not be "
                + "shared in the pull requests channel: Pull request not found on GitHub. (KAZ_NOT_018)");
    }

    @Test
    void onAgentPullRequestLinked_unexpectedFailure_commentsWithoutTheFailuresDetails() {
        // Arrange
        when(pullRequestShareService.createShare(eq(agent), eq(organizationId), any()))
                .thenThrow(new IllegalStateException("connection reset"));

        // Act
        listener.onAgentPullRequestLinked(event);

        // Assert
        verify(commentService).createAgentComment(agent, ticket, "The pull request acme/fabrikam#42 could not be "
                + "shared in the pull requests channel: an unexpected error occurred");
    }

    @Test
    void onAgentPullRequestLinked_agentLeftTheOrganization_sharesNothingAndCommentsNothing() {
        // Arrange
        when(userQueryService.findAgent(organizationId, agent.getId())).thenReturn(Optional.empty());

        // Act
        listener.onAgentPullRequestLinked(event);

        // Assert
        verify(pullRequestShareService, never()).createShare(any(), any(), any());
        verify(commentService, never()).createAgentComment(any(), any(), anyString());
    }

    @Test
    void onAgentPullRequestLinked_agentNotActive_sharesNothingAndCommentsNothing() {
        // Arrange
        agent.setStatus(UserStatus.DISABLED);

        // Act
        listener.onAgentPullRequestLinked(event);

        // Assert
        assertNothingWritten();
    }

    @Test
    void onAgentPullRequestLinked_agentHasNoMembership_sharesNothingAndCommentsNothing() {
        // Arrange
        when(organizationMemberQueryService.findMember(organizationId, agent.getId())).thenReturn(Optional.empty());

        // Act
        listener.onAgentPullRequestLinked(event);

        // Assert
        assertNothingWritten();
    }

    @Test
    void onAgentPullRequestLinked_membershipDisabled_sharesNothingAndCommentsNothing() {
        // Arrange
        membership.setStatus(OrganizationMemberStatus.DISABLED);

        // Act
        listener.onAgentPullRequestLinked(event);

        // Assert
        assertNothingWritten();
    }

    @Test
    void onAgentPullRequestLinked_organizationDisabled_sharesNothingAndCommentsNothing() {
        // Arrange
        organization.setStatus(OrganizationStatus.DISABLED);

        // Act
        listener.onAgentPullRequestLinked(event);

        // Assert
        assertNothingWritten();
    }

    @Test
    void onAgentPullRequestLinked_agentIsGuest_sharesNothingAndCommentsNothing() {
        // Arrange
        membership.setRole(OrganizationMemberRole.GUEST);

        // Act
        listener.onAgentPullRequestLinked(event);

        // Assert
        assertNothingWritten();
    }

    @Test
    void onAgentPullRequestLinked_agentMayNotOpenKazan_sharesNothingAndCommentsNothing() {
        // Arrange
        when(appAccessQueryService.hasAppAccess(membership, App.KAZAN)).thenReturn(false);

        // Act
        listener.onAgentPullRequestLinked(event);

        // Assert
        assertNothingWritten();
    }

    /**
     * A merged agent pull request has every share of it marked MERGED, for the organization, repository and number
     * the merge names.
     */
    @Test
    void onAgentPullRequestMerged_marksTheSharesOfThePullRequestMerged() {
        // Act
        listener.onAgentPullRequestMerged(new AgentPullRequestMergedEvent(organizationId, REPOSITORY, NUMBER));

        // Assert
        verify(pullRequestShareService).markMerged(organizationId, REPOSITORY, NUMBER);
        verifyNoInteractions(loggingService);
    }

    /**
     * A failing update is logged as an error for the alerting and not thrown, since the merge has committed and an
     * async listener has no caller.
     */
    @Test
    void onAgentPullRequestMerged_updateFails_logsAnErrorAndThrowsNothing() {
        // Arrange
        RuntimeException failure = new IllegalStateException("database unavailable");
        doThrow(failure).when(pullRequestShareService).markMerged(organizationId, REPOSITORY, NUMBER);

        // Act
        listener.onAgentPullRequestMerged(new AgentPullRequestMergedEvent(organizationId, REPOSITORY, NUMBER));

        // Assert
        verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.HANDLER),
                eq(AgentPullRequestShareListenerLogConstant.AGENT_SHARES_NOT_MARKED_MERGED), eq(failure),
                eq(organizationId), eq(REPOSITORY), eq(NUMBER));
    }

    private void assertNothingWritten() {
        verify(pullRequestShareService, never()).createShare(any(), any(), any());
        verify(commentService, never()).createAgentComment(any(), any(), anyString());
        verifyNoInteractions(ticketQueryService);
    }
}
