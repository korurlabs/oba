package com.korur.oba.apps.kazan.ticket.helper;

// 1. Framework-level

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.board.enums.BoardMemberRole;
import com.korur.oba.apps.kazan.board.service.BoardAccessService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.TicketAssignee;
import com.korur.oba.apps.kazan.ticket.repository.TicketAssigneeRepository;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.apps.kazan.ticket.validator.TicketValidator;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.access.exception.ExceptionDomainAccessError;
import com.korur.oba.shrine.access.validator.AppAccessValidator;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.service.UserQueryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Purpose:
 * What putting an agent on its own free ticket stores, and that a refusal stores nothing, through
 * {@link KazanAgentTicketAssigner}.
 *
 * Bigger picture:
 * The rules of each check are the validators' own tests.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@ExtendWith(MockitoExtension.class)
class KazanAgentTicketAssignerUnitTest {

    @Mock
    private TicketRepository ticketRepository;
    @Mock
    private TicketAssigneeRepository ticketAssigneeRepository;
    @Mock
    private TicketValidator ticketValidator;
    @Mock
    private AppAccessValidator appAccessValidator;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private BoardAccessService boardAccessService;
    @Mock
    private LoggingService loggingService;

    private KazanAgentTicketAssigner assigner;

    private final UUID organizationId = UUID.randomUUID();
    private final UUID ticketId = UUID.randomUUID();
    private final UUID agentUserId = UUID.randomUUID();
    private final UUID boardId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        assigner = new KazanAgentTicketAssigner(ticketRepository, ticketAssigneeRepository, ticketValidator,
                appAccessValidator, userQueryService, boardAccessService, loggingService);
    }

    @Nested
    @DisplayName("Putting an agent on its own free ticket for its duty")
    class AssignForDutyStart {

        // The organization has the live ticket, the lock holds it and nobody is on it.
        private Ticket aLockedFreeTicket() {
            Ticket ticket = Ticket.builder().id(ticketId).board(Board.builder().id(boardId).build()).build();
            when(ticketRepository.lockByIdAndOrganizationId(ticketId, organizationId))
                    .thenReturn(Optional.of(ticketId));
            when(ticketRepository.findById(ticketId)).thenReturn(Optional.of(ticket));
            when(ticketValidator.ensureLiveTicketFound(Optional.of(ticket), ticketId)).thenReturn(ticket);
            when(ticketAssigneeRepository.existsByTicketIdWithDeleted(ticketId)).thenReturn(false);
            return ticket;
        }

        // The id names an agent of the organization.
        private User anAgentOfTheOrganization() {
            User agent = User.builder().id(agentUserId).build();
            when(userQueryService.findAgent(organizationId, agentUserId)).thenReturn(Optional.of(agent));
            when(ticketValidator.ensureAgentOfOrganization(Optional.of(agent), ticketId, agentUserId))
                    .thenReturn(agent);
            return agent;
        }

        @Test
        @DisplayName("The ticket is saved with one assignee, the agent")
        void ownFreeTicket_isSavedWithTheAgentAsOnlyAssignee() {
            // Arrange: the agent's free ticket is held.
            Ticket ticket = aLockedFreeTicket();
            User agent = anAgentOfTheOrganization();

            // Act: put the agent on it.
            assigner.assignForDutyStart(organizationId, ticketId, agentUserId);

            // Assert: the saved ticket has the agent as its only assignee.
            ArgumentCaptor<Ticket> saved = ArgumentCaptor.forClass(Ticket.class);
            verify(ticketRepository).save(saved.capture());
            assertThat(saved.getValue()).isSameAs(ticket);
            assertThat(saved.getValue().getAssignees()).extracting(TicketAssignee::getUser).containsExactly(agent);
            assertThat(saved.getValue().getAssignees()).extracting(TicketAssignee::getTicket).containsExactly(ticket);
            // Assert: the agent's access to Kazan was checked.
            verify(appAccessValidator).ensureUsersHaveAppAccess(organizationId, App.KAZAN, List.of(agentUserId));
        }

        @Test
        @DisplayName("Whether somebody is on the ticket is read only once the ticket is held")
        void assignees_areReadAfterTheLock() {
            // Arrange: the agent's free ticket is held.
            aLockedFreeTicket();
            anAgentOfTheOrganization();

            // Act: put the agent on it.
            assigner.assignForDutyStart(organizationId, ticketId, agentUserId);

            // Assert: the lock comes before the read of the assignees.
            InOrder order = inOrder(ticketRepository, ticketAssigneeRepository);
            order.verify(ticketRepository).lockByIdAndOrganizationId(ticketId, organizationId);
            order.verify(ticketAssigneeRepository).existsByTicketIdWithDeleted(ticketId);
        }

        @Test
        @DisplayName("A ticket the organization does not have is never read by id, and nothing is saved")
        void lockFindsNothing_readsNoTicketByIdAndSavesNothing() {
            // Arrange: the lock finds no live ticket of the organization.
            when(ticketRepository.lockByIdAndOrganizationId(ticketId, organizationId)).thenReturn(Optional.empty());
            when(ticketValidator.ensureLiveTicketFound(Optional.empty(), ticketId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_TICKET_FOUND));

            // Act and Assert: the call is refused as not found.
            assertThatThrownBy(() -> assigner.assignForDutyStart(organizationId, ticketId, agentUserId))
                    .isInstanceOf(NotFoundException.class);

            // Assert: the read that knows no organization never ran.
            verify(ticketRepository, never()).findById(any());
            verify(ticketRepository, never()).save(any());
        }

        @Test
        @DisplayName("An agent without access to Kazan saves nothing")
        void noAppAccess_savesNothing() {
            // Arrange: the agent may not open Kazan.
            doThrow(new ValidationException(ExceptionDomainAccessError.VAL_MEMBER_WITHOUT_APP_ACCESS))
                    .when(appAccessValidator)
                    .ensureUsersHaveAppAccess(organizationId, App.KAZAN, List.of(agentUserId));

            // Act and Assert: the call is refused.
            assertThatThrownBy(() -> assigner.assignForDutyStart(organizationId, ticketId, agentUserId))
                    .isInstanceOf(ValidationException.class);

            // Assert: nothing is saved.
            verify(ticketRepository, never()).save(any());
        }

        @Test
        @DisplayName("A held ticket that cannot be read saves nothing")
        void noTicket_savesNothing() {
            // Arrange: the lock answers, but the read by id finds no ticket.
            when(ticketRepository.lockByIdAndOrganizationId(ticketId, organizationId))
                    .thenReturn(Optional.of(ticketId));
            when(ticketRepository.findById(ticketId)).thenReturn(Optional.empty());
            when(ticketValidator.ensureLiveTicketFound(Optional.empty(), ticketId))
                    .thenThrow(new NotFoundException(ExceptionDomainKazanError.NOT_TICKET_FOUND));

            // Act and Assert: the call is refused.
            assertThatThrownBy(() -> assigner.assignForDutyStart(organizationId, ticketId, agentUserId))
                    .isInstanceOf(NotFoundException.class);

            // Assert: nothing is saved.
            verify(ticketRepository, never()).save(any());
        }

        @Test
        @DisplayName("A ticket that is not the agent's own free one gets no assignee and is not saved")
        void ticketRefused_savesNothing() {
            // Arrange: the check of the held ticket refuses it.
            Ticket ticket = aLockedFreeTicket();
            doThrow(new InternalServerErrorException())
                    .when(ticketValidator).ensureUnassignedTicketOfAgent(ticket, agentUserId, false);

            // Act and Assert: the call is refused.
            assertThatThrownBy(() -> assigner.assignForDutyStart(organizationId, ticketId, agentUserId))
                    .isInstanceOf(InternalServerErrorException.class);

            // Assert: the ticket is left as it was.
            assertThat(ticket.getAssignees()).isEmpty();
            verify(ticketRepository, never()).save(any());
        }

        @Test
        @DisplayName("An id that names no agent of the organization gets no assignment")
        void noAgentOfTheOrganization_savesNothing() {
            // Arrange: the ticket passes, but the organization has no such agent.
            Ticket ticket = aLockedFreeTicket();
            when(userQueryService.findAgent(organizationId, agentUserId)).thenReturn(Optional.empty());
            when(ticketValidator.ensureAgentOfOrganization(Optional.empty(), ticketId, agentUserId))
                    .thenThrow(new InternalServerErrorException());

            // Act and Assert: the call is refused.
            assertThatThrownBy(() -> assigner.assignForDutyStart(organizationId, ticketId, agentUserId))
                    .isInstanceOf(InternalServerErrorException.class);

            // Assert: the ticket is left as it was.
            assertThat(ticket.getAssignees()).isEmpty();
            verify(ticketRepository, never()).save(any());
        }

        @Test
        @DisplayName("An agent the ticket's board refuses gets no assignee, and the refusal reaches the caller")
        void boardRoleRefused_savesNothing() {
            // Arrange
            // The ticket and the agent pass.
            Ticket ticket = aLockedFreeTicket();
            anAgentOfTheOrganization();
            // The agent's role on the board is too low.
            ForbiddenException refusal =
                    new ForbiddenException(ExceptionDomainKazanError.SEC_INSUFFICIENT_BOARD_PERMISSIONS);
            when(boardAccessService.verifyBoardAccess(organizationId, boardId, agentUserId, BoardMemberRole.MEMBER))
                    .thenThrow(refusal);

            // Act and Assert: the caller gets the refusal of the board.
            assertThatThrownBy(() -> assigner.assignForDutyStart(organizationId, ticketId, agentUserId))
                    .isSameAs(refusal);

            // Assert: the ticket is left as it was.
            assertThat(ticket.getAssignees()).isEmpty();
            verify(ticketRepository, never()).save(any());
        }

        @Test
        @DisplayName("The role MEMBER is asked for on the held ticket's board, after the lock and before the save")
        void boardRole_isCheckedOnTheBoardOfTheHeldTicket() {
            // Arrange: the agent's free ticket on its board is held.
            Ticket ticket = aLockedFreeTicket();
            anAgentOfTheOrganization();

            // Act: put the agent on it.
            assigner.assignForDutyStart(organizationId, ticketId, agentUserId);

            // Assert: first the lock, then the role on the ticket's board, then the save.
            InOrder order = inOrder(ticketRepository, boardAccessService);
            order.verify(ticketRepository).lockByIdAndOrganizationId(ticketId, organizationId);
            order.verify(boardAccessService)
                    .verifyBoardAccess(organizationId, boardId, agentUserId, BoardMemberRole.MEMBER);
            order.verify(ticketRepository).save(ticket);
        }
    }
}
