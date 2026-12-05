package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.delivery.DeliveryProposalProperties;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.event.AgentTicketUpdateRequestedEvent;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

@ExtendWith(MockitoExtension.class)
class AgentRunTicketReporterUnitTest {

    private static final String WEB_URL = "https://kaya.example.com";
    private static final String COMMENT = "The PLAN run failed: no plan. Session: none";

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    private AgentRunTicketReporter reporter;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentUserId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        reporter = reporterFor(WEB_URL);
    }

    /**
     * For an agent still in the organization, a comment asks the ticket app for the comment alone, with no target stage
     * and no stages to move from.
     */
    @Test
    void comment_liveAgent_asksTheTicketAppForTheCommentAlone() {
        agentIsLive();

        reporter.comment(organizationId, agentUserId, ticketId, COMMENT);

        verify(applicationEventPublisher).publishEvent(new AgentTicketUpdateRequestedEvent(organizationId, ticketId,
                agentUserId, COMMENT, null, Set.of()));
    }

    // A comment needs an author: an agent that left the organization has none to write it.
    /**
     * When the organization's agent lookup no longer finds the agent, a comment asks the ticket app for nothing.
     */
    @Test
    void comment_agentLeftTheOrganization_asksForNothing() {
        when(userQueryService.findAgent(organizationId, agentUserId)).thenReturn(Optional.empty());

        reporter.comment(organizationId, agentUserId, ticketId, COMMENT);

        verifyNoInteractions(applicationEventPublisher);
    }

    /**
     * For a run whose ticket was deleted, a comment asks the ticket app for nothing and does not look up the agent.
     */
    @Test
    void comment_runWhoseTicketWasDeleted_asksForNothingAndReadsNoAgent() {
        reporter.comment(organizationId, agentUserId, null, COMMENT);

        verifyNoInteractions(userQueryService, applicationEventPublisher);
    }

    /**
     * A move asks the ticket app for the move alone, to IN_PROGRESS and only from the given TODO stage, with no comment
     * and without looking up the agent, so a person's later move is never undone.
     */
    @Test
    void move_ticket_asksForTheMoveFromTheGivenStagesAlone() {
        Set<AgentTicketStage> fromStages = Set.of(AgentTicketStage.TODO);

        reporter.move(organizationId, ticketId, agentUserId, fromStages, AgentTicketStage.IN_PROGRESS);

        verify(applicationEventPublisher).publishEvent(new AgentTicketUpdateRequestedEvent(organizationId, ticketId,
                agentUserId, null, AgentTicketStage.IN_PROGRESS, fromStages));
        verifyNoInteractions(userQueryService);
    }

    /**
     * For a run whose ticket was deleted, a move asks the ticket app for nothing.
     */
    @Test
    void move_runWhoseTicketWasDeleted_asksForNothing() {
        reporter.move(organizationId, null, agentUserId, Set.of(AgentTicketStage.TODO), AgentTicketStage.IN_PROGRESS);

        verifyNoInteractions(applicationEventPublisher);
    }

    /**
     * For an agent still in the organization, the end of a run asks in one request for the move back to TODO from the
     * stages a failed run resets, and for the comment.
     */
    @Test
    void reportEnd_liveAgent_asksForTheMoveBackToTodoAndTheCommentInOneRequest() {
        agentIsLive();

        reporter.reportEnd(organizationId, agentUserId, ticketId, COMMENT);

        verify(applicationEventPublisher).publishEvent(new AgentTicketUpdateRequestedEvent(organizationId, ticketId,
                agentUserId, COMMENT, AgentTicketStage.TODO, AgentRunConstant.STATUSES_RESET_ON_FAILURE));
    }

    // The ticket must not stay in progress after its run ended, even when nobody can sign the comment.
    /**
     * When the agent left the organization, the end of a run still asks for the move back to TODO from the stages a
     * failed run resets, without a comment.
     */
    @Test
    void reportEnd_agentLeftTheOrganization_asksForTheMoveBackAlone() {
        when(userQueryService.findAgent(organizationId, agentUserId)).thenReturn(Optional.empty());

        reporter.reportEnd(organizationId, agentUserId, ticketId, COMMENT);

        verify(applicationEventPublisher).publishEvent(new AgentTicketUpdateRequestedEvent(organizationId, ticketId,
                agentUserId, null, AgentTicketStage.TODO, AgentRunConstant.STATUSES_RESET_ON_FAILURE));
    }

    /**
     * Whether the web app's origin ends with a slash or not, the link is the origin followed once by the path of the
     * ticket's runs page on its board, with no double slash.
     */
    @Test
    void ticketRunsUrl_originWithOrWithoutTrailingSlash_linksTheTicketsRunsPageOnce() {
        UUID boardId = UUID.randomUUID();
        String expected = WEB_URL + "/runs/boards/" + boardId + "/tickets/" + ticketId;

        assertThat(reporter.ticketRunsUrl(boardId, ticketId)).isEqualTo(expected);
        assertThat(reporterFor(WEB_URL + "/").ticketRunsUrl(boardId, ticketId)).isEqualTo(expected);
    }

    private AgentRunTicketReporter reporterFor(String webUrl) {
        return new AgentRunTicketReporter(userQueryService, applicationEventPublisher,
                new DeliveryProposalProperties(webUrl), new LoggingService());
    }

    private void agentIsLive() {
        when(userQueryService.findAgent(organizationId, agentUserId))
                .thenReturn(Optional.of(User.builder().id(agentUserId).kind(UserKind.AGENT).build()));
    }
}
