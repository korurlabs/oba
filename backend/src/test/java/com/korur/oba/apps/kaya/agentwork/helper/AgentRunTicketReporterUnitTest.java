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
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.constant.AgentRunConstant;
import com.korur.oba.apps.kaya.agentwork.dto.AgentWaitingTicket;
import com.korur.oba.apps.kaya.delivery.DeliveryProposalProperties;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.dto.AgentTicketView;
import com.korur.oba.shrine.agent.dto.AgentWaitingItem;
import com.korur.oba.shrine.agent.enums.AgentTicketStage;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.event.AgentReminderRequestedEvent;
import com.korur.oba.shrine.agent.event.AgentTicketPhaseChangedEvent;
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
         * notifyOwner hands the organization, the agent, the ticket, the phase and the text to
         * AgentHelper.notifyOwnerAboutTicket, which finds and tells the owner, and publishes the
         * AgentTicketPhaseChangedEvent of the same phase for the agent's card.
         */
        @Test
        @DisplayName("The agent's owner is told about the ticket with the text, and the card shows the phase")
        void ticketAndText_areSentToTheOwnerAndThePhaseIsReported() {
            // Act: the agent tells its owner that its build waits for another ticket.
            reporter.notifyOwner(organizationId, agentUserId, ticketId, AgentWorkPhase.BUILD_WAITING, COMMENT);

            // Assert: the helper gets the ticket, the phase and the text, and the phase is reported for the card.
            verify(agentHelper).notifyOwnerAboutTicket(organizationId, agentUserId, ticketId,
                    AgentWorkPhase.BUILD_WAITING, COMMENT);
            verify(applicationEventPublisher).publishEvent(new AgentTicketPhaseChangedEvent(organizationId, ticketId,
                    agentUserId, AgentWorkPhase.BUILD_WAITING));
        }

        /**
         * For a deleted ticket (a null ticket id), notifyOwner publishes no AgentTicketPhaseChangedEvent, since the
         * card has no line for it, and leaves telling nobody to AgentHelper.notifyOwnerAboutTicket.
         */
        @Test
        @DisplayName("A deleted ticket reports no phase")
        void deletedTicket_reportsNoPhase() {
            // Act: the agent tells its owner about a ticket that was deleted.
            reporter.notifyOwner(organizationId, agentUserId, null, AgentWorkPhase.BACK_TO_TODO, COMMENT);

            // Assert: no phase is published, and the helper gets the null ticket.
            verifyNoInteractions(applicationEventPublisher);
            verify(agentHelper).notifyOwnerAboutTicket(organizationId, agentUserId, null,
                    AgentWorkPhase.BACK_TO_TODO, COMMENT);
        }
    }

    @Nested
    @DisplayName("Telling the people who may decide the agent's plan")
    class NotifyDeciders {

        /**
         * notifyDeciders hands AgentHelper.requestTicketNotice the organization, the agent, the ticket, the text and,
         * as recipients, the active ADMIN and OWNER members that the app access lookup keeps as able to open Kaya,
         * with the phase PLAN_WAITING, and publishes the AgentTicketPhaseChangedEvent of that phase for the card.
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

            // Assert: the message is asked for the two who may open Kaya, and the card shows that the plan waits.
            verify(agentHelper).requestTicketNotice(organizationId, agentUserId, ticketId,
                    AgentWorkPhase.PLAN_WAITING, COMMENT, AgentRunConstant.NOTICE_LABEL_REVIEWER,
                    Set.of(admin, owner));
            verify(applicationEventPublisher).publishEvent(new AgentTicketPhaseChangedEvent(organizationId, ticketId,
                    agentUserId, AgentWorkPhase.PLAN_WAITING));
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
            verify(agentHelper).requestTicketNotice(organizationId, agentUserId, ticketId,
                    AgentWorkPhase.PLAN_WAITING, COMMENT, AgentRunConstant.NOTICE_LABEL_REVIEWER, Set.of());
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

            // Assert: no member or app access is read, no phase is published, and the message request names nobody.
            verifyNoInteractions(organizationMemberQueryService, appAccessQueryService, applicationEventPublisher);
            verify(agentHelper).requestTicketNotice(organizationId, agentUserId, null, AgentWorkPhase.PLAN_WAITING,
                    COMMENT, AgentRunConstant.NOTICE_LABEL_REVIEWER, Set.of());
        }
    }

    @Nested
    @DisplayName("Telling the person who assigned the agent why no plan run started")
    class NotifyAssigner {

        /**
         * notifyAssigner asks AgentHelper.requestTicketNotice for one notice to the assigner alone, labelled
         * "Assigned by", with the phase NOT_STARTED, whose text says that no plan run started, followed by the
         * reason, and publishes the AgentTicketPhaseChangedEvent of that phase for the card.
         */
        @Test
        @DisplayName("The assigner alone is named, as the one who assigned, with the reason no plan run started")
        void noPlanRunStarted_tellsTheAssignerTheReason() {
            // Arrange: a person assigned the agent, and the agent cannot be started.
            UUID assignerUserId = UUID.randomUUID();

            // Act: the agent tells the assigner why no plan run started.
            reporter.notifyAssigner(organizationId, agentUserId, ticketId, assignerUserId,
                    AgentRunConstant.NO_PLAN_RUN_REASON_AGENT_NOT_STARTABLE);

            // Assert: one notice names the assigner after the label, with the reason after the fixed opening, and
            // the card shows that no work started.
            verify(agentHelper).requestTicketNotice(organizationId, agentUserId, ticketId,
                    AgentWorkPhase.NOT_STARTED, String.format(AgentRunConstant.NOTICE_NO_PLAN_RUN_STARTED,
                            AgentRunConstant.NO_PLAN_RUN_REASON_AGENT_NOT_STARTABLE),
                    AgentRunConstant.NOTICE_LABEL_ASSIGNED_BY, Set.of(assignerUserId));
            verify(applicationEventPublisher).publishEvent(new AgentTicketPhaseChangedEvent(organizationId, ticketId,
                    agentUserId, AgentWorkPhase.NOT_STARTED));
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
         * reportEnd also passes the same text about the same ticket to AgentHelper.notifyOwnerAboutTicket, with the
         * phase BACK_TO_TODO, so the owner who must take the ticket over is told, and the card shows that phase.
         */
        @Test
        @DisplayName("The owner is told the same text, because the owner must take the ticket over")
        void runEnded_tellsTheOwnerTheSameText() {
            // Arrange
            // The agent is still in the organization.
            agentIsLive();

            // Act: the run ends without its result.
            reporter.reportEnd(organizationId, agentUserId, ticketId, COMMENT);

            // Assert: the owner is told about the ticket with the comment's text, and the card shows the ticket back
            // in TODO.
            verify(agentHelper).notifyOwnerAboutTicket(organizationId, agentUserId, ticketId,
                    AgentWorkPhase.BACK_TO_TODO, COMMENT);
            verify(applicationEventPublisher).publishEvent(new AgentTicketPhaseChangedEvent(organizationId, ticketId,
                    agentUserId, AgentWorkPhase.BACK_TO_TODO));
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

    @Nested
    @DisplayName("Showing where the agent's work on a ticket stands")
    class ReportPhase {

        /**
         * reportPhase publishes one AgentTicketPhaseChangedEvent with the organization, the ticket, the agent and the
         * phase, and reads no agent.
         */
        @Test
        @DisplayName("A live ticket's phase is published for the agent's card")
        void liveTicket_publishesThePhase() {
            // Act: the agent's build opened its pull request.
            reporter.reportPhase(organizationId, ticketId, agentUserId, AgentWorkPhase.PR_OPEN);

            // Assert: one phase event names the ticket, the agent and the phase, and no agent is read.
            verify(applicationEventPublisher).publishEvent(new AgentTicketPhaseChangedEvent(organizationId, ticketId,
                    agentUserId, AgentWorkPhase.PR_OPEN));
            verifyNoInteractions(userQueryService);
        }

        /**
         * For a run whose ticket was deleted (a null ticket id), reportPhase publishes nothing, since the card has
         * no line for it.
         */
        @Test
        @DisplayName("A deleted ticket's phase is not published")
        void deletedTicket_publishesNothing() {
            // Act: the run of a deleted ticket reaches a new phase.
            reporter.reportPhase(organizationId, null, agentUserId, AgentWorkPhase.BUILDING);

            // Assert: nothing is published.
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    @Nested
    @DisplayName("Asking for the agent's morning reminder of its waiting tickets")
    class RequestReminder {

        /**
         * With a plan waiting, a build waiting and a run to retry, requestReminder publishes one
         * AgentReminderRequestedEvent with one item per ticket in the given order: the plan names the active
         * admins and owners who may open Kaya as Reviewer, the build and the retry name the agent's owner as Owner,
         * and each text is its reminder with the link of the ticket's agent runs.
         */
        @Test
        @DisplayName("Each waiting ticket gets its block, naming the deciders for a plan and the owner otherwise")
        void planBuildAndRetry_eachNamesItsPeopleWithTheLink() {
            // Arrange
            // The organization has an admin who may open Kaya, and the agent has an owner.
            UUID admin = UUID.randomUUID();
            UUID ownerUserId = UUID.randomUUID();
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                    Set.of(OrganizationMemberRole.ADMIN, OrganizationMemberRole.OWNER))).thenReturn(Set.of(admin));
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAYA, Set.of(admin)))
                    .thenReturn(Set.of(admin));
            agentIsLiveWithOwner(ownerUserId);
            // Three tickets on one board wait: a plan, a build and a run to retry.
            UUID boardId = UUID.randomUUID();
            AgentTicketView planTicket = ticket(boardId, "KZN-1");
            AgentTicketView buildTicket = ticket(boardId, "KZN-2");
            AgentTicketView retryTicket = ticket(boardId, "KZN-3");
            List<AgentWaitingTicket> waitingTickets = List.of(
                    new AgentWaitingTicket(organizationId, agentUserId, planTicket, AgentWorkPhase.PLAN_WAITING),
                    new AgentWaitingTicket(organizationId, agentUserId, buildTicket, AgentWorkPhase.BUILD_WAITING),
                    new AgentWaitingTicket(organizationId, agentUserId, retryTicket, AgentWorkPhase.BACK_TO_TODO));

            // Act: the morning run asks for the agent's reminder.
            reporter.requestReminder(organizationId, agentUserId, waitingTickets);

            // Assert: one reminder lists the three tickets in order, each with its people, label and link.
            verify(applicationEventPublisher).publishEvent(new AgentReminderRequestedEvent(organizationId,
                    agentUserId, List.of(
                            new AgentWaitingItem(planTicket.id(), "KZN-1", AgentWorkPhase.PLAN_WAITING,
                                    String.format(AgentRunConstant.REMINDER_PLAN_WAITING,
                                            reporter.ticketRunsUrl(boardId, planTicket.id())),
                                    AgentRunConstant.NOTICE_LABEL_REVIEWER, Set.of(admin)),
                            new AgentWaitingItem(buildTicket.id(), "KZN-2", AgentWorkPhase.BUILD_WAITING,
                                    String.format(AgentRunConstant.REMINDER_BUILD_WAITING,
                                            reporter.ticketRunsUrl(boardId, buildTicket.id())),
                                    AgentConstant.NOTICE_LABEL_OWNER, Set.of(ownerUserId)),
                            new AgentWaitingItem(retryTicket.id(), "KZN-3", AgentWorkPhase.BACK_TO_TODO,
                                    String.format(AgentRunConstant.REMINDER_RETRY,
                                            reporter.ticketRunsUrl(boardId, retryTicket.id())),
                                    AgentConstant.NOTICE_LABEL_OWNER, Set.of(ownerUserId)))));
        }

        /**
         * When the organization's agent lookup no longer finds the agent, requestReminder still publishes the
         * reminder, whose owner blocks name nobody, so the card still shows each ticket's phase.
         */
        @Test
        @DisplayName("An agent that left the organization names no owner, and the reminder is still asked for")
        void agentLeftTheOrganization_namesNoOwner() {
            // Arrange
            // Nobody may decide a plan, and the organization no longer has the agent.
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                    Set.of(OrganizationMemberRole.ADMIN, OrganizationMemberRole.OWNER))).thenReturn(Set.of());
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAYA, Set.of()))
                    .thenReturn(Set.of());
            when(userQueryService.findAgent(organizationId, agentUserId)).thenReturn(Optional.empty());
            UUID boardId = UUID.randomUUID();
            AgentTicketView retryTicket = ticket(boardId, "KZN-4");

            // Act: the morning run asks for the reminder of a run to retry.
            reporter.requestReminder(organizationId, agentUserId, List.of(
                    new AgentWaitingTicket(organizationId, agentUserId, retryTicket, AgentWorkPhase.BACK_TO_TODO)));

            // Assert: the reminder's block names nobody under the owner label.
            verify(applicationEventPublisher).publishEvent(new AgentReminderRequestedEvent(organizationId,
                    agentUserId, List.of(new AgentWaitingItem(retryTicket.id(), "KZN-4", AgentWorkPhase.BACK_TO_TODO,
                            String.format(AgentRunConstant.REMINDER_RETRY,
                                    reporter.ticketRunsUrl(boardId, retryTicket.id())),
                            AgentConstant.NOTICE_LABEL_OWNER, Set.of()))));
        }

        /**
         * For an agent whose owner was removed (a null owner id), requestReminder names nobody in the owner blocks.
         */
        @Test
        @DisplayName("An agent without an owner names nobody for a waiting build")
        void agentWithoutOwner_namesNobody() {
            // Arrange
            // Nobody may decide a plan, and the agent's owner was removed.
            when(organizationMemberQueryService.findActiveHumanUserIdsByRoles(organizationId,
                    Set.of(OrganizationMemberRole.ADMIN, OrganizationMemberRole.OWNER))).thenReturn(Set.of());
            when(appAccessQueryService.findUserIdsWithAppAccess(organizationId, App.KAYA, Set.of()))
                    .thenReturn(Set.of());
            agentIsLiveWithOwner(null);
            UUID boardId = UUID.randomUUID();
            AgentTicketView buildTicket = ticket(boardId, "KZN-5");

            // Act: the morning run asks for the reminder of a waiting build.
            reporter.requestReminder(organizationId, agentUserId, List.of(
                    new AgentWaitingTicket(organizationId, agentUserId, buildTicket, AgentWorkPhase.BUILD_WAITING)));

            // Assert: the reminder's block names nobody under the owner label.
            verify(applicationEventPublisher).publishEvent(new AgentReminderRequestedEvent(organizationId,
                    agentUserId, List.of(new AgentWaitingItem(buildTicket.id(), "KZN-5",
                            AgentWorkPhase.BUILD_WAITING, String.format(AgentRunConstant.REMINDER_BUILD_WAITING,
                                    reporter.ticketRunsUrl(boardId, buildTicket.id())),
                            AgentConstant.NOTICE_LABEL_OWNER, Set.of()))));
        }
    }

    private AgentRunTicketReporter reporterFor(String webUrl) {
        return new AgentRunTicketReporter(userQueryService, organizationMemberQueryService, appAccessQueryService,
                agentHelper, applicationEventPublisher, new DeliveryProposalProperties(webUrl), new LoggingService());
    }

    /** An agent the organization still has, with the given owner, who may be null when the owner was removed. */
    private void agentIsLiveWithOwner(UUID ownerUserId) {
        when(userQueryService.findAgent(organizationId, agentUserId))
                .thenReturn(Optional.of(User.builder().id(agentUserId).kind(UserKind.AGENT)
                        .agentDetail(UserAgentDetail.builder().organizationId(organizationId).ownerUserId(ownerUserId)
                                .build()).build()));
    }

    /** A live TODO ticket of the organization on the board, with the key. */
    private AgentTicketView ticket(UUID boardId, String key) {
        return new AgentTicketView(UUID.randomUUID(), key, "Title", "Description", AgentTicketStage.TODO, false,
                boardId, organizationId, false);
    }

    /** An agent the organization still has, so it may write comments on its tickets. */
    private void agentIsLive() {
        when(userQueryService.findAgent(organizationId, agentUserId))
                .thenReturn(Optional.of(User.builder().id(agentUserId).kind(UserKind.AGENT)
                        .agentDetail(UserAgentDetail.builder().organizationId(organizationId).build()).build()));
    }
}
