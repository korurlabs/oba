package com.korur.oba.shrine.agent.helper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataIntegrityViolationException;

// 2. Third-party
import org.hibernate.exception.ConstraintViolationException;

// 3. Java SDK
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.dto.response.AppGrantResponse;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.enums.AppGrantTargetType;
import com.korur.oba.shrine.access.service.AppAccessQueryService;
import com.korur.oba.shrine.agent.constant.AgentConstant;
import com.korur.oba.shrine.agent.enums.AgentWorkPhase;
import com.korur.oba.shrine.agent.event.AgentTicketNoticeRequestedEvent;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserAgentDetail;
import com.korur.oba.shrine.identity.enums.AgentRole;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AgentHelperUnitTest {

    @Mock
    private AppAccessQueryService appAccessQueryService;
    @Mock
    private AuditLogMapper auditLogMapper;
    @Mock
    private AuditService auditService;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private ApplicationEventPublisher applicationEventPublisher;

    private AgentHelper agentHelper;

    @BeforeEach
    void setUp() {
        agentHelper = new AgentHelper(appAccessQueryService, auditLogMapper, auditService, userQueryService,
                applicationEventPublisher, new LoggingService());
    }

    @Test
    void isNameConflict_nameIndexInCauseChain_returnsTrue() {
        assertTrue(AgentHelper.isNameConflict(integrityViolation(AgentConstant.AGENT_NAME_UNIQUE_INDEX)));
    }

    @Test
    void isNameConflict_otherConstraintOrNoConstraint_returnsFalse() {
        assertFalse(AgentHelper.isNameConflict(integrityViolation("users_email_uk")));
        assertFalse(AgentHelper.isNameConflict(new DataIntegrityViolationException("violation")));
    }

    @Test
    void userGrants_mixedGrants_keepsOnlyTheAgentsUserGrants() {
        User actor = User.builder().id(UUID.randomUUID()).build();
        UUID organizationId = UUID.randomUUID();
        UUID agentId = UUID.randomUUID();
        UUID agentGrantId = UUID.randomUUID();
        when(appAccessQueryService.listGrants(actor, organizationId)).thenReturn(List.of(
                grant(agentGrantId, App.KAZAN, AppGrantTargetType.USER, agentId),
                grant(UUID.randomUUID(), App.SKILLS, AppGrantTargetType.USER, UUID.randomUUID()),
                grant(UUID.randomUUID(), App.KALKAN, AppGrantTargetType.GROUP, null)));

        Map<UUID, App> grants = agentHelper.userGrants(actor, organizationId, agentId);

        assertEquals(Map.of(agentGrantId, App.KAZAN), grants);
    }

    @Test
    void describe_roleAndApps_listsAppNamesInNameOrder() {
        User agent = User.builder().id(UUID.randomUUID())
                .agentDetail(UserAgentDetail.builder().role(AgentRole.SALES_ENGINEER).build())
                .build();

        Map<String, Object> values = agentHelper.describe(agent, List.of(App.OTAK, App.KAZAN));

        assertEquals("SALES_ENGINEER", values.get(AgentConstant.FIELD_ROLE));
        assertEquals(List.of("KAZAN", "OTAK"), values.get(AgentConstant.FIELD_APPS));
        assertFalse(values.containsKey(AgentConstant.FIELD_OWNER_USER_ID));
    }

    @Test
    void describe_agentWithOwner_recordsTheOwner() {
        UUID ownerUserId = UUID.randomUUID();
        User agent = User.builder().id(UUID.randomUUID())
                .agentDetail(UserAgentDetail.builder().role(AgentRole.SALES_ENGINEER).ownerUserId(ownerUserId).build())
                .build();

        Map<String, Object> values = agentHelper.describe(agent, List.of(App.KAZAN));

        assertEquals(ownerUserId.toString(), values.get(AgentConstant.FIELD_OWNER_USER_ID));
    }

    @Nested
    @DisplayName("Telling an agent's owner about a ticket")
    class NotifyOwnerAboutTicket {

        private static final String NOTICE = "The run ended without a result. Take the ticket over.";

        private final UUID organizationId = UUID.randomUUID();
        private final UUID agentUserId = UUID.randomUUID();
        private final UUID ticketId = UUID.randomUUID();

        /**
         * For an agent of the organization with an owner, notifyOwnerAboutTicket publishes exactly one
         * AgentTicketNoticeRequestedEvent from the agent, about the ticket, with the phase and the text, to the owner
         * alone, and returns the owner as the person told.
         */
        @Test
        @DisplayName("The owner of an agent of the organization is the only one told about the ticket, with its phase")
        void agentWithOwner_tellsTheOwnerAlone() {
            // Arrange
            // The agent belongs to the organization and has an owner.
            UUID ownerUserId = UUID.randomUUID();
            when(userQueryService.findAgent(organizationId, agentUserId))
                    .thenReturn(Optional.of(anAgentOwnedBy(organizationId, agentUserId, ownerUserId)));

            // Act: the agent tells its owner about the ticket.
            Set<UUID> ownerTold = agentHelper.notifyOwnerAboutTicket(organizationId, agentUserId, ticketId,
                    AgentWorkPhase.BACK_TO_TODO, NOTICE);

            // Assert: one notice is asked for, from the agent, about the ticket and its phase, naming the owner alone
            // as owner.
            verify(applicationEventPublisher).publishEvent(new AgentTicketNoticeRequestedEvent(organizationId,
                    ticketId, agentUserId, AgentWorkPhase.BACK_TO_TODO, NOTICE, AgentConstant.NOTICE_LABEL_OWNER,
                    Set.of(ownerUserId)));
            // Assert: the owner is named as the person told.
            assertEquals(Set.of(ownerUserId), ownerTold);
        }

        /**
         * For an agent of the organization without an owner, notifyOwnerAboutTicket publishes no event and returns
         * an empty set.
         */
        @Test
        @DisplayName("An agent without an owner tells nobody")
        void agentWithoutOwner_tellsNobody() {
            // Arrange
            // The agent belongs to the organization, but its owner was removed.
            when(userQueryService.findAgent(organizationId, agentUserId))
                    .thenReturn(Optional.of(anAgentOwnedBy(organizationId, agentUserId, null)));

            // Act: the agent tries to tell its owner about the ticket.
            Set<UUID> ownerTold = agentHelper.notifyOwnerAboutTicket(organizationId, agentUserId, ticketId,
                    AgentWorkPhase.BACK_TO_TODO, NOTICE);

            // Assert: no message is asked for and nobody is named as told.
            verifyNoInteractions(applicationEventPublisher);
            assertEquals(Set.of(), ownerTold);
        }

        /**
         * When the organization's agent lookup no longer finds the agent, notifyOwnerAboutTicket publishes no event
         * and returns an empty set.
         */
        @Test
        @DisplayName("An agent that left the organization tells nobody")
        void agentLeftTheOrganization_tellsNobody() {
            // Arrange
            // The organization no longer has the agent.
            when(userQueryService.findAgent(organizationId, agentUserId)).thenReturn(Optional.empty());

            // Act: the gone agent tries to tell its owner about the ticket.
            Set<UUID> ownerTold = agentHelper.notifyOwnerAboutTicket(organizationId, agentUserId, ticketId,
                    AgentWorkPhase.BACK_TO_TODO, NOTICE);

            // Assert: no message is asked for and nobody is named as told.
            verifyNoInteractions(applicationEventPublisher);
            assertEquals(Set.of(), ownerTold);
        }

        /**
         * For a deleted ticket (a null ticket id), notifyOwnerAboutTicket never looks up the agent, publishes no
         * event and returns an empty set.
         */
        @Test
        @DisplayName("A deleted ticket tells nobody, and the agent is not looked up")
        void deletedTicket_tellsNobodyAndReadsNoAgent() {
            // Arrange: the run's ticket was deleted, so there is no ticket id.

            // Act: the agent tries to tell its owner about the deleted ticket.
            Set<UUID> ownerTold = agentHelper.notifyOwnerAboutTicket(organizationId, agentUserId, null,
                    AgentWorkPhase.BACK_TO_TODO, NOTICE);

            // Assert: the agent is not read, no message is asked for and nobody is named as told.
            verifyNoInteractions(userQueryService, applicationEventPublisher);
            assertEquals(Set.of(), ownerTold);
        }
    }

    @Nested
    @DisplayName("Finding the owner of an agent of the organization")
    class FindOwnerOfAgent {

        private final UUID organizationId = UUID.randomUUID();
        private final UUID agentUserId = UUID.randomUUID();

        /**
         * For an agent of the organization with an owner, findOwnerOfAgent returns that owner alone.
         */
        @Test
        @DisplayName("The owner of an agent of the organization is found")
        void agentWithOwner_findsTheOwner() {
            // Arrange
            // The agent belongs to the organization and has an owner.
            UUID ownerUserId = UUID.randomUUID();
            when(userQueryService.findAgent(organizationId, agentUserId))
                    .thenReturn(Optional.of(anAgentOwnedBy(organizationId, agentUserId, ownerUserId)));

            // Act: the agent's owner is looked up.
            Set<UUID> owner = agentHelper.findOwnerOfAgent(organizationId, agentUserId);

            // Assert: the owner alone is found.
            assertEquals(Set.of(ownerUserId), owner);
        }

        /**
         * For an agent of the organization whose owner was removed (a null owner id), findOwnerOfAgent returns an
         * empty set.
         */
        @Test
        @DisplayName("An agent without an owner has nobody")
        void agentWithoutOwner_findsNobody() {
            // Arrange
            // The agent belongs to the organization, but its owner was removed.
            when(userQueryService.findAgent(organizationId, agentUserId))
                    .thenReturn(Optional.of(anAgentOwnedBy(organizationId, agentUserId, null)));

            // Act: the agent's owner is looked up.
            Set<UUID> owner = agentHelper.findOwnerOfAgent(organizationId, agentUserId);

            // Assert: nobody is found.
            assertEquals(Set.of(), owner);
        }

        /**
         * When the organization's agent lookup no longer finds the agent, findOwnerOfAgent returns an empty set.
         */
        @Test
        @DisplayName("An agent that left the organization has nobody")
        void agentLeftTheOrganization_findsNobody() {
            // Arrange
            // The organization no longer has the agent.
            when(userQueryService.findAgent(organizationId, agentUserId)).thenReturn(Optional.empty());

            // Act: the gone agent's owner is looked up.
            Set<UUID> owner = agentHelper.findOwnerOfAgent(organizationId, agentUserId);

            // Assert: nobody is found.
            assertEquals(Set.of(), owner);
        }
    }

    @Nested
    @DisplayName("Asking for a direct message from an agent about a ticket")
    class RequestTicketNotice {

        private static final String NOTICE = "The plan waits for your decision.";

        private final UUID organizationId = UUID.randomUUID();
        private final UUID agentUserId = UUID.randomUUID();
        private final UUID ticketId = UUID.randomUUID();

        /**
         * With two recipients, requestTicketNotice publishes exactly one AgentTicketNoticeRequestedEvent from the
         * agent, about the ticket, with the phase and the text, to both recipients.
         */
        @Test
        @DisplayName("Every recipient is named in one notice request from the agent about the ticket and its phase, after the label")
        void recipients_areNamedInOneNoticeRequest() {
            // Arrange
            // Two people must act on the ticket.
            UUID admin = UUID.randomUUID();
            UUID owner = UUID.randomUUID();

            // Act: the agent asks for a notice to both of them as reviewers.
            agentHelper.requestTicketNotice(organizationId, agentUserId, ticketId, AgentWorkPhase.PLAN_WAITING,
                    NOTICE, "Reviewer", Set.of(admin, owner));

            // Assert: one notice request names the agent, the ticket, the phase, the text, the label and both people.
            verify(applicationEventPublisher).publishEvent(new AgentTicketNoticeRequestedEvent(organizationId,
                    ticketId, agentUserId, AgentWorkPhase.PLAN_WAITING, NOTICE, "Reviewer", Set.of(admin, owner)));
        }

        /**
         * With an empty set of recipients, requestTicketNotice publishes no event.
         */
        @Test
        @DisplayName("With nobody to tell, no message is asked for")
        void nobodyToTell_asksForNoMessage() {
            // Arrange: nobody must act on the ticket, so there are no recipients.

            // Act: the agent asks for a message to nobody.
            agentHelper.requestTicketNotice(organizationId, agentUserId, ticketId, AgentWorkPhase.PLAN_WAITING,
                    NOTICE, "Reviewer", Set.of());

            // Assert: no message is asked for.
            verifyNoInteractions(applicationEventPublisher);
        }
    }

    /** An agent of the organization with this owner, or without an owner when it is null. */
    private static User anAgentOwnedBy(UUID organizationId, UUID agentUserId, UUID ownerUserId) {
        return User.builder().id(agentUserId).kind(UserKind.AGENT)
                .agentDetail(UserAgentDetail.builder().organizationId(organizationId).ownerUserId(ownerUserId).build())
                .build();
    }

    private static AppGrantResponse grant(UUID id, App app, AppGrantTargetType targetType, UUID userId) {
        return new AppGrantResponse(id, app, targetType, userId, "Agent", null, null, null, Instant.now());
    }

    private static DataIntegrityViolationException integrityViolation(String constraintName) {
        return new DataIntegrityViolationException("violation",
                new ConstraintViolationException("violation", new SQLException("duplicate"), constraintName));
    }
}
