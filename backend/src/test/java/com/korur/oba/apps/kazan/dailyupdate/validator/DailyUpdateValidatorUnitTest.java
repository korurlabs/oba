package com.korur.oba.apps.kazan.dailyupdate.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import org.springframework.data.jpa.domain.Specification;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.chat.entity.ChatMessage;
import com.korur.oba.apps.kazan.dailyupdate.dto.request.DailyUpdateTicketRequest;
import com.korur.oba.apps.kazan.dailyupdate.entity.DailyUpdate;
import com.korur.oba.apps.kazan.dailyupdate.exception.ExceptionDomainDailyUpdateError;
import com.korur.oba.apps.kazan.dailyupdate.mock_data.DailyUpdateMocks;
import com.korur.oba.apps.kazan.dailyupdate.repository.DailyUpdateRepository;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.dojo.exception.enums.ExceptionSecurityError;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.access.enums.App;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.service.OrganizationAccessService;

@ExtendWith(MockitoExtension.class)
class DailyUpdateValidatorUnitTest {

    @Mock
    private DailyUpdateRepository dailyUpdateRepository;
    @Mock
    private UserQueryService userQueryService;
    @Mock
    private OrganizationAccessService organizationAccessService;

    private DailyUpdateValidator validator;

    @BeforeEach
    void setUp() {
        validator = new DailyUpdateValidator(dailyUpdateRepository, userQueryService, organizationAccessService,
                new LoggingService());
    }

    private static List<DailyUpdateTicketRequest> lines(int count) {
        List<DailyUpdateTicketRequest> lines = new ArrayList<>();
        for (int index = 0; index < count; index++) {
            lines.add(new DailyUpdateTicketRequest(UUID.randomUUID(), 10, null));
        }
        return lines;
    }

    @Nested
    class EnsureWithinLimits {

        @Test
        void oneTicketAtBoundaries_passes() {
            List<DailyUpdateTicketRequest> lines = List.of(
                    new DailyUpdateTicketRequest(UUID.randomUUID(), 0, "n".repeat(500)));

            assertThatCode(() -> validator.ensureWithinLimits(lines, "f".repeat(2000), "q".repeat(2000)))
                    .doesNotThrowAnyException();
        }

        @Test
        void thirtyTickets_passes() {
            assertThatCode(() -> validator.ensureWithinLimits(lines(30), null, null)).doesNotThrowAnyException();
        }

        @Test
        void zeroTickets_throwsValidationException() {
            assertThatThrownBy(() -> validator.ensureWithinLimits(List.of(), null, null))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void nullTickets_throwsValidationException() {
            assertThatThrownBy(() -> validator.ensureWithinLimits(null, null, null))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void thirtyOneTickets_throwsValidationException() {
            assertThatThrownBy(() -> validator.ensureWithinLimits(lines(31), null, null))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void noteOf501Characters_throwsValidationException() {
            List<DailyUpdateTicketRequest> lines = List.of(
                    new DailyUpdateTicketRequest(UUID.randomUUID(), 10, "n".repeat(501)));

            assertThatThrownBy(() -> validator.ensureWithinLimits(lines, null, null))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void percentageOutOfRange_throwsValidationException() {
            List<DailyUpdateTicketRequest> over = List.of(new DailyUpdateTicketRequest(UUID.randomUUID(), 101, null));
            List<DailyUpdateTicketRequest> under = List.of(new DailyUpdateTicketRequest(UUID.randomUUID(), -1, null));
            List<DailyUpdateTicketRequest> missing = List.of(
                    new DailyUpdateTicketRequest(UUID.randomUUID(), null, null));

            assertThatThrownBy(() -> validator.ensureWithinLimits(over, null, null))
                    .isInstanceOf(ValidationException.class);
            assertThatThrownBy(() -> validator.ensureWithinLimits(under, null, null))
                    .isInstanceOf(ValidationException.class);
            assertThatThrownBy(() -> validator.ensureWithinLimits(missing, null, null))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void lineWithoutTicketId_throwsValidationException() {
            List<DailyUpdateTicketRequest> lines = List.of(new DailyUpdateTicketRequest(null, 10, null));

            assertThatThrownBy(() -> validator.ensureWithinLimits(lines, null, null))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        void focusOrQuestionsOf2001Characters_throwsValidationException() {
            List<DailyUpdateTicketRequest> lines = lines(1);

            assertThatThrownBy(() -> validator.ensureWithinLimits(lines, "f".repeat(2001), null))
                    .isInstanceOf(ValidationException.class);
            assertThatThrownBy(() -> validator.ensureWithinLimits(lines, null, "q".repeat(2001)))
                    .isInstanceOf(ValidationException.class);
        }
    }

    @Nested
    class EnsureNoDuplicateTickets {

        @Test
        void duplicateTicket_throwsValidationExceptionWithDuplicateCode() {
            UUID ticketId = UUID.randomUUID();
            List<DailyUpdateTicketRequest> lines = List.of(
                    new DailyUpdateTicketRequest(ticketId, 10, null),
                    new DailyUpdateTicketRequest(UUID.randomUUID(), 10, null),
                    new DailyUpdateTicketRequest(ticketId, 20, "again"));

            assertThatThrownBy(() -> validator.ensureNoDuplicateTickets(lines))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.VAL_DAILY_UPDATE_DUPLICATE_TICKET.getCode()));
        }

        @Test
        void distinctTickets_passes() {
            assertThatCode(() -> validator.ensureNoDuplicateTickets(lines(5))).doesNotThrowAnyException();
        }
    }

    @Nested
    class EnsureTicketsAccessible {

        @Test
        void everyTicketFound_passes() {
            Ticket ticket = DailyUpdateMocks.ticket(DailyUpdateMocks.board("B"), "B-1", "T", 0);

            assertThatCode(() -> validator.ensureTicketsAccessible(List.of(ticket.getId()), List.of(ticket)))
                    .doesNotThrowAnyException();
        }

        @Test
        void ticketMissing_throwsNotFoundWithTicketCode() {
            UUID missingId = UUID.randomUUID();

            assertThatThrownBy(() -> validator.ensureTicketsAccessible(List.of(missingId), List.of()))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.NOT_TICKET_FOUND.getCode()));
        }
    }

    @Nested
    class EnsureAuthor {

        @Test
        void differentUser_throwsForbiddenWithSecurityCode() {
            User author = DailyUpdateMocks.user();
            DailyUpdate dailyUpdate = DailyUpdateMocks.dailyUpdate(author, null, null);

            assertThatThrownBy(() -> validator.ensureAuthor(dailyUpdate, DailyUpdateMocks.user()))
                    .isInstanceOfSatisfying(ForbiddenException.class, (ForbiddenException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.SEC_CANNOT_MODIFY_OTHERS_UPDATE.getCode()));
        }

        @Test
        void sameUserWithEqualButDistinctIdInstance_passes() {
            User author = DailyUpdateMocks.user();
            User caller = DailyUpdateMocks.user();
            caller.setId(new UUID(author.getId().getMostSignificantBits(), author.getId().getLeastSignificantBits()));
            DailyUpdate dailyUpdate = DailyUpdateMocks.dailyUpdate(author, null, null);

            assertThatCode(() -> validator.ensureAuthor(dailyUpdate, caller)).doesNotThrowAnyException();
        }
    }

    @Nested
    class EnsureDailyUpdateVisible {

        @Test
        void updateVisible_returnsIt() {
            DailyUpdate dailyUpdate = DailyUpdateMocks.dailyUpdate(DailyUpdateMocks.user(), null, null);
            when(dailyUpdateRepository.findOne(any(Specification.class))).thenReturn(Optional.of(dailyUpdate));

            DailyUpdate result = validator.ensureDailyUpdateVisible(Set.of(UUID.randomUUID()), dailyUpdate.getId());

            assertThat(result).isSameAs(dailyUpdate);
        }

        @Test
        void updateInvisible_throwsNotFoundWithUpdateCode() {
            when(dailyUpdateRepository.findOne(any(Specification.class))).thenReturn(Optional.empty());

            assertThatThrownBy(() -> validator.ensureDailyUpdateVisible(Set.of(), UUID.randomUUID()))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.NOT_DAILY_UPDATE_FOUND.getCode()));
        }
    }

    @Nested
    class EnsureDateRangeValid {

        @Test
        void fromAfterTo_throwsValidationException() {
            assertThatThrownBy(() -> validator.ensureDateRangeValid(LocalDate.of(2026, 10, 20), LocalDate.of(2026, 10, 19)))
                    .isInstanceOfSatisfying(ValidationException.class, (ValidationException exception) ->
                            assertThat(exception.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.VAL_DAILY_UPDATE_FROM_AFTER_TO.getCode()));
        }

        @Test
        void equalOrOpenEndedDates_pass() {
            LocalDate day = LocalDate.of(2026, 10, 19);

            assertThatCode(() -> {
                validator.ensureDateRangeValid(day, day);
                validator.ensureDateRangeValid(day, null);
                validator.ensureDateRangeValid(null, day);
                validator.ensureDateRangeValid(null, null);
            }).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Checking that an agent may post in Kazan as a person would")
    class EnsureAgentMayPost {

        private final UUID organizationId = UUID.randomUUID();
        private final UUID agentUserId = UUID.randomUUID();

        /** An agent of the organization with the given account status. */
        private User anAgent(UserStatus status) {
            User agent = User.builder().status(status).build();
            agent.setId(agentUserId);
            return agent;
        }

        /**
         * An active agent of the organization that passes the MEMBER and Kazan checks is returned, so the caller
         * posts in its name.
         */
        @Test
        @DisplayName("An active agent that is a member with Kazan is returned")
        void activeMemberWithKazan_isReturned() {
            // Arrange: the agent is active in the organization.
            User agent = anAgent(UserStatus.ACTIVE);
            when(userQueryService.findAgent(organizationId, agentUserId)).thenReturn(Optional.of(agent));

            // Act: the agent's right to post is checked.
            User checked = validator.ensureAgentMayPost(organizationId, agentUserId);

            // Assert: the agent is returned after the organization, role and app check.
            assertThat(checked).isSameAs(agent);
            verify(organizationAccessService).verifyOrganizationAccess(organizationId,
                    agentUserId, OrganizationMemberRole.MEMBER, App.KAZAN);
        }

        /** An agent that is no agent of the organization is not found, and no access is checked. */
        @Test
        @DisplayName("An agent that is not in the organization is not found")
        void agentNotInOrganization_isNotFound() {
            // Arrange: the organization has no such agent.
            when(userQueryService.findAgent(organizationId, agentUserId)).thenReturn(Optional.empty());

            // Act and Assert: an agent the organization does not have is not found, and no access is checked.
            assertThatThrownBy(() -> validator.ensureAgentMayPost(organizationId, agentUserId))
                    .isInstanceOf(NotFoundException.class);
            verifyNoInteractions(organizationAccessService);
        }

        /** A disabled agent account is refused before its membership is checked. */
        @Test
        @DisplayName("A disabled agent is refused")
        void disabledAgent_isRefused() {
            // Arrange: the agent's account is disabled.
            when(userQueryService.findAgent(organizationId, agentUserId))
                    .thenReturn(Optional.of(anAgent(UserStatus.DISABLED)));

            // Act and Assert: a disabled agent is refused, and no access is checked.
            assertThatThrownBy(() -> validator.ensureAgentMayPost(organizationId, agentUserId))
                    .isInstanceOf(ForbiddenException.class);
            verifyNoInteractions(organizationAccessService);
        }

        /** An agent that lost Kazan, or whose membership or organization is disabled, is refused by that check. */
        @Test
        @DisplayName("An agent refused by the organization, role and app check is refused")
        void accessRefused_isRefused() {
            // Arrange: the agent is active, but the organization, role and app check refuses it.
            when(userQueryService.findAgent(organizationId, agentUserId))
                    .thenReturn(Optional.of(anAgent(UserStatus.ACTIVE)));
            doThrow(new ForbiddenException(ExceptionSecurityError.FORBIDDEN)).when(organizationAccessService)
                    .verifyOrganizationAccess(organizationId, agentUserId, OrganizationMemberRole.MEMBER, App.KAZAN);

            // Act and Assert: the agent is refused as the access check refused it.
            assertThatThrownBy(() -> validator.ensureAgentMayPost(organizationId, agentUserId))
                    .isInstanceOf(ForbiddenException.class);
        }
    }

    @Nested
    @DisplayName("Deciding whether an agent's notice has a channel and somebody to tell")
    class IsAgentNoticeAllowed {

        private final UUID organizationId = UUID.randomUUID();
        private final UUID agentUserId = UUID.randomUUID();

        /** A notice with an Updates channel and at least one recipient who can read it is allowed. */
        @Test
        @DisplayName("A channel and a reader allow the notice")
        void channelAndReader_isAllowed() {
            // Act: a notice with an Updates channel and one reader is weighed.
            boolean noticeToPost = validator.isAgentNoticeAllowed(organizationId, agentUserId, "KZN-7",
                    UUID.randomUUID(), List.of(UUID.randomUUID()));

            // Assert: the notice is allowed.
            assertThat(noticeToPost).isTrue();
        }

        /** Without an Updates channel there is nowhere to post, so the notice is not allowed. */
        @Test
        @DisplayName("Without an Updates channel the notice is not allowed")
        void noChannel_isNotAllowed() {
            // Act: a notice without an Updates channel is weighed.
            boolean noticeToPost = validator.isAgentNoticeAllowed(organizationId, agentUserId, "KZN-7", null,
                    List.of());

            // Assert: the notice is not allowed.
            assertThat(noticeToPost).isFalse();
        }

        /** With an Updates channel that none of the recipients can read, the notice tells nobody. */
        @Test
        @DisplayName("Without a recipient who can read the channel the notice is not allowed")
        void noReader_isNotAllowed() {
            // Act: a notice with an Updates channel and no reader is weighed.
            boolean noticeToPost = validator.isAgentNoticeAllowed(organizationId, agentUserId, "KZN-7",
                    UUID.randomUUID(), List.of());

            // Assert: the notice is not allowed.
            assertThat(noticeToPost).isFalse();
        }
    }

    @Nested
    @DisplayName("Checking that a duty run's notice has a channel and a person who can read it")
    class EnsureDutyNoticeCanBeSent {

        private final UUID organizationId = UUID.randomUUID();
        private final UUID runId = UUID.randomUUID();

        /** A notice with an Updates channel and a named person who can read it may be posted. */
        @Test
        @DisplayName("A channel and a reader let the notice pass")
        void channelAndReader_passes() {
            // Act and Assert: a notice with an Updates channel and one reader is not refused.
            assertThatCode(() -> validator.ensureDutyNoticeCanBeSent(organizationId, runId, UUID.randomUUID(),
                    List.of(UUID.randomUUID()))).doesNotThrowAnyException();
        }

        /** Without an Updates channel there is nowhere to post, so the caller learns that nobody was told. */
        @Test
        @DisplayName("Without an Updates channel the notice is refused")
        void noChannel_isRefused() {
            // Act and Assert: a notice without an Updates channel is refused with the state code.
            assertThatThrownBy(() -> validator.ensureDutyNoticeCanBeSent(organizationId, runId, null, List.of()))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo(
                                    ExceptionDomainDailyUpdateError.STA_AGENT_DUTY_NOTICE_NOT_SENDABLE.getCode()));
        }

        /** A named person who cannot read the channel would not be told, so the notice is refused. */
        @Test
        @DisplayName("Without a named person who can read the channel the notice is refused")
        void noReader_isRefused() {
            // Act and Assert: a notice with an Updates channel and no reader is refused with the state code.
            assertThatThrownBy(() -> validator.ensureDutyNoticeCanBeSent(organizationId, runId, UUID.randomUUID(),
                    List.of()))
                    .isInstanceOfSatisfying(ConflictException.class, (ConflictException exception) ->
                            assertThat(exception.getErrorCode()).isEqualTo(
                                    ExceptionDomainDailyUpdateError.STA_AGENT_DUTY_NOTICE_NOT_SENDABLE.getCode()));
        }
    }

    @Nested
    @DisplayName("Weighing whether a chat reply is input for the agent of its thread")
    class IsInputForTheAgent {

        private final UUID agentUserId = UUID.randomUUID();

        /** A reply in the agent's thread by the given kind of author, as the chat stores it. */
        private ChatMessage aReplyBy(UserKind authorKind) {
            User author = User.builder().email("author@example.com").kind(authorKind).build();
            author.setId(UUID.randomUUID());
            ChatMessage reply = ChatMessage.builder().author(author).content("hello").build();
            reply.setId(UUID.randomUUID());
            return reply;
        }

        /** A person's unchanged reply in the agent's thread that mentions the agent is input for it. */
        @Test
        @DisplayName("A person's unchanged reply in the agent's thread that mentions it is input")
        void personsReplyMentioningTheAgent_isInput() {
            // Act: a person's reply in the agent's thread that mentions the agent is weighed.
            boolean inputForTheAgent = validator.isInputForTheAgent(aReplyBy(UserKind.HUMAN), agentUserId,
                    List.of(agentUserId));

            // Assert: the reply is input.
            assertThat(inputForTheAgent).isTrue();
        }

        /** An agent's own answer mentions the person, so an agent's reply never counts, or the agents would loop. */
        @Test
        @DisplayName("A reply by an agent is no input")
        void replyByAnAgent_isNoInput() {
            // Act: an agent's reply that mentions the thread's agent is weighed.
            boolean inputForTheAgent = validator.isInputForTheAgent(aReplyBy(UserKind.AGENT), agentUserId,
                    List.of(agentUserId));

            // Assert: the reply is no input.
            assertThat(inputForTheAgent).isFalse();
        }

        /** A thread outside the Updates channel, or under a person's message, has no agent to give input to. */
        @Test
        @DisplayName("A reply outside an agent's thread is no input")
        void replyOutsideAnAgentsThread_isNoInput() {
            // Act: a person's reply in a thread without an agent is weighed.
            boolean inputForTheAgent = validator.isInputForTheAgent(aReplyBy(UserKind.HUMAN), null,
                    List.of(agentUserId));

            // Assert: the reply is no input.
            assertThat(inputForTheAgent).isFalse();
        }

        /** An edited reply no longer shows the words that were sent, so a plan may not read them. */
        @Test
        @DisplayName("An edited reply is no input")
        void editedReply_isNoInput() {
            // Arrange: the person edited the reply after sending it.
            ChatMessage reply = aReplyBy(UserKind.HUMAN);
            reply.setEditedAt(Instant.now());

            // Act: the edited reply is weighed.
            boolean inputForTheAgent = validator.isInputForTheAgent(reply, agentUserId, List.of(agentUserId));

            // Assert: the reply is no input.
            assertThat(inputForTheAgent).isFalse();
        }

        /** A deleted reply is gone from the thread, so a plan may not read it. */
        @Test
        @DisplayName("A deleted reply is no input")
        void deletedReply_isNoInput() {
            // Arrange: the person deleted the reply after sending it.
            ChatMessage reply = aReplyBy(UserKind.HUMAN);
            reply.setDeleted(true);

            // Act: the deleted reply is weighed.
            boolean inputForTheAgent = validator.isInputForTheAgent(reply, agentUserId, List.of(agentUserId));

            // Assert: the reply is no input.
            assertThat(inputForTheAgent).isFalse();
        }

        /** A reply that does not mention the agent talks to the others in the thread. */
        @Test
        @DisplayName("A reply that does not mention the thread's agent is no input")
        void replyWithoutTheAgentsMention_isNoInput() {
            // Act: a person's reply in the agent's thread that mentions someone else is weighed.
            boolean inputForTheAgent = validator.isInputForTheAgent(aReplyBy(UserKind.HUMAN), agentUserId,
                    List.of(UUID.randomUUID()));

            // Assert: the reply is no input.
            assertThat(inputForTheAgent).isFalse();
        }
    }
}
