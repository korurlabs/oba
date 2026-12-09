package com.korur.oba.apps.kaya.agentwork.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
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
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.event.AgentTicketUpdateRequestedEvent;
import com.korur.oba.shrine.agent.helper.AgentHelper;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

@ExtendWith(MockitoExtension.class)
class AgentRunTicketReporterUnitTest {

    private static final String WEB_URL = "https://kaya.example.com";
    private static final String COMMENT = "The PLAN run failed: no plan. Session: none";

    @Mock
    private UserQueryService userQueryService;

    @Mock
    private OrganizationMemberQueryService organizationMemberQueryService;

    @Mock
    private AppAccessQueryService appAccessQueryService;

    @Mock
    private AgentHelper agentHelper;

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

    @Nested
    @DisplayName("Telling the agent's owner about a ticket")
    class NotifyOwner {

        /**
         * notifyOwner hands the organization, the agent, the ticket and the text to
         * AgentHelper.notifyOwnerAboutTicket, which finds and tells the owner, and publishes no event of its own.
         */
        @Test
        @DisplayName("The agent's owner is told about the ticket with the text")
        void ticketAndText_areSentToTheOwner() {
            // Act: the agent tells its owner about the ticket.
            reporter.notifyOwner(organizationId, agentUserId, ticketId, COMMENT);

            // Assert: the helper gets the ticket and the text, and the reporter asks for no message itself.
            verify(agentHelper).notifyOwnerAboutTicket(organizationId, agentUserId, ticketId, COMMENT);
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("Telling the people who may decide the agent's plan")
    class NotifyDeciders {

        /**
         * notifyDeciders hands AgentHelper.requestTicketNotice the organization, the agent, the ticket, the text and,
         * as recipients, the active ADMIN and OWNER members that the app access lookup keeps as able to open Kaya,
         * and publishes no event of its own.
         */
        @Test
        @DisplayName("The active admins and owners who may open Kaya are the ones told about the plan")
        void adminsAndOwnersWithKaya_areTheOnesTold() {
            // Arrange
            // The organization has three active admins and owners who are people.
            UUID admin = UUID.randomUUID();
            UUID owner = UUID.randomUUID();
            Set<UUID> adminsAndOwners = Set.of(admin, owner, UUID.randomUUID());
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                    Set.of(OrganizationMemberRole.ADMIN, OrganizationMemberRole.OWNER))).thenReturn(adminsAndOwners);
            // Only two of them may open Kaya, where the plan is decided.
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAYA, adminsAndOwners))
                    .thenReturn(Set.of(admin, owner));

            // Act: the agent's plan waits for a decision.
            reporter.notifyDeciders(organizationId, agentUserId, ticketId, COMMENT);

            // Assert: the message is asked for the two who may open Kaya, and the reporter publishes nothing itself.
            verify(agentHelper).requestTicketNotice(organizationId, agentUserId, ticketId, COMMENT,
                    AgentRunConstant.NOTICE_LABEL_REVIEWER, Set.of(admin, owner));
            verifyNoInteractions(applicationEventPublisher);
        }

        /**
         * When the app access lookup keeps no ADMIN or OWNER, notifyDeciders hands AgentHelper.requestTicketNotice
         * an empty set of recipients, for which no message is asked.
         */
        @Test
        @DisplayName("Without an admin or owner who may open Kaya, nobody is told")
        void nobodyMayDecide_nobodyIsTold() {
            // Arrange
            // The organization has no active admin or owner who is a person, so nobody may open Kaya to decide.
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                    Set.of(OrganizationMemberRole.ADMIN, OrganizationMemberRole.OWNER))).thenReturn(Set.of());
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAYA, Set.of()))
                    .thenReturn(Set.of());

            // Act: the agent's plan waits for a decision.
            reporter.notifyDeciders(organizationId, agentUserId, ticketId, COMMENT);

            // Assert: the message request names nobody to tell.
            verify(agentHelper).requestTicketNotice(organizationId, agentUserId, ticketId, COMMENT,
                    AgentRunConstant.NOTICE_LABEL_REVIEWER, Set.of());
        }

        /**
         * For a deleted ticket (a null ticket id), notifyDeciders looks up no member and no app access, and hands
         * AgentHelper.requestTicketNotice an empty set of recipients.
         */
        @Test
        @DisplayName("A deleted ticket tells nobody, and no member is looked up")
        void deletedTicket_tellsNobodyAndReadsNoMember() {
            // Arrange: the run's ticket was deleted, so there is no ticket id.

            // Act: the plan of the deleted ticket waits for a decision.
            reporter.notifyDeciders(organizationId, agentUserId, null, COMMENT);

            // Assert: no member or app access is read, and the message request names nobody to tell.
            verifyNoInteractions(organizationMemberQueryService, appAccessQueryService);
            verify(agentHelper).requestTicketNotice(organizationId, agentUserId, null, COMMENT,
                    AgentRunConstant.NOTICE_LABEL_REVIEWER, Set.of());
        }
    }

    @Nested
    @DisplayName("Telling the person who assigned the agent why no plan run started")
    class NotifyAssigner {

        /**
         * notifyAssigner asks AgentHelper.requestTicketNotice for one notice to the assigner alone, labelled
         * "Assigned by", whose text says that no plan run started, followed by the reason.
         */
        @Test
        @DisplayName("The assigner alone is named, as the one who assigned, with the reason no plan run started")
        void noPlanRunStarted_tellsTheAssignerTheReason() {
            // Arrange: a person assigned the agent, and the agent cannot be started.
            UUID assignerUserId = UUID.randomUUID();

            // Act: the agent tells the assigner why no plan run started.
            reporter.notifyAssigner(organizationId, agentUserId, ticketId, assignerUserId,
                    AgentRunConstant.NO_PLAN_RUN_REASON_AGENT_NOT_STARTABLE);

            // Assert: one notice names the assigner after the label, with the reason after the fixed opening.
            verify(agentHelper).requestTicketNotice(organizationId, agentUserId, ticketId,
                    String.format(AgentRunConstant.NOTICE_NO_PLAN_RUN_STARTED,
                            AgentRunConstant.NO_PLAN_RUN_REASON_AGENT_NOT_STARTABLE),
                    AgentRunConstant.NOTICE_LABEL_ASSIGNED_BY, Set.of(assignerUserId));
        }
    }

    @Nested
    @DisplayName("Reporting a run that ended without its result")
    class ReportEnd {

        /**
         * For an agent still in the organization, reportEnd publishes one AgentTicketUpdateRequestedEvent that asks
         * for the move back to TODO from the stages a failed run resets, together with the comment.
         */
        @Test
        @DisplayName("A live agent's ticket goes back to TODO with the comment, in one request")
        void liveAgent_asksForTheMoveBackToTodoAndTheCommentInOneRequest() {
            // Arrange
            // The agent is still in the organization.
            agentIsLive();

            // Act: the run ends without its result.
            reporter.reportEnd(organizationId, agentUserId, ticketId, COMMENT);

            // Assert: one request moves the ticket back to TODO from the reset stages and writes the comment.
            verify(applicationEventPublisher).publishEvent(new AgentTicketUpdateRequestedEvent(organizationId,
                    ticketId, agentUserId, COMMENT, AgentTicketStage.TODO, AgentRunConstant.STATUSES_RESET_ON_FAILURE));
        }

        /**
         * When the agent left the organization, reportEnd still publishes the AgentTicketUpdateRequestedEvent for the
         * move back to TODO from the stages a failed run resets, but with no comment, so the ticket does not stay in
         * progress although nobody can sign the comment.
         */
        @Test
        @DisplayName("A gone agent's ticket still goes back to TODO, without a comment")
        void agentLeftTheOrganization_asksForTheMoveBackWithoutAComment() {
            // Arrange
            // The organization no longer has the agent.
            when(userQueryService.findAgent(organizationId, agentUserId)).thenReturn(Optional.empty());

            // Act: the run ends without its result.
            reporter.reportEnd(organizationId, agentUserId, ticketId, COMMENT);

            // Assert: the ticket is moved back to TODO from the reset stages, and no comment is asked for.
            verify(applicationEventPublisher).publishEvent(new AgentTicketUpdateRequestedEvent(organizationId,
                    ticketId, agentUserId, null, AgentTicketStage.TODO, AgentRunConstant.STATUSES_RESET_ON_FAILURE));
        }

        /**
         * reportEnd also passes the same text about the same ticket to AgentHelper.notifyOwnerAboutTicket, so the
         * owner who must take the ticket over is told.
         */
        @Test
        @DisplayName("The owner is told the same text, because the owner must take the ticket over")
        void runEnded_tellsTheOwnerTheSameText() {
            // Arrange
            // The agent is still in the organization.
            agentIsLive();

            // Act: the run ends without its result.
            reporter.reportEnd(organizationId, agentUserId, ticketId, COMMENT);

            // Assert: the owner is told about the ticket with the comment's text.
            verify(agentHelper).notifyOwnerAboutTicket(organizationId, agentUserId, ticketId, COMMENT);
        }

        /**
         * For a run whose ticket was deleted (a null ticket id), reportEnd never looks up the agent and publishes no
         * event; the owner path gets the null ticket, which AgentHelper.notifyOwnerAboutTicket answers by telling
         * nobody.
         */
        @Test
        @DisplayName("A run whose ticket was deleted asks for nothing, and the agent is not looked up")
        void deletedTicket_asksForNothingAndReadsNoAgent() {
            // Act: the run of a deleted ticket ends without its result.
            reporter.reportEnd(organizationId, agentUserId, null, COMMENT);

            // Assert: the agent is not read and no move, comment or message is asked for.
            verifyNoInteractions(userQueryService, applicationEventPublisher);
        }
    }

    private AgentRunTicketReporter reporterFor(String webUrl) {
        return new AgentRunTicketReporter(userQueryService, organizationMemberQueryService, appAccessQueryService,
                agentHelper, applicationEventPublisher, new DeliveryProposalProperties(webUrl), new LoggingService());
    }

    /** An agent the organization still has, so it may write comments on its tickets. */
    private void agentIsLive() {
        when(userQueryService.findAgent(organizationId, agentUserId))
                .thenReturn(Optional.of(User.builder().id(agentUserId).kind(UserKind.AGENT)
                        .agentDetail(UserAgentDetail.builder().organizationId(organizationId).build()).build()));
    }
}
