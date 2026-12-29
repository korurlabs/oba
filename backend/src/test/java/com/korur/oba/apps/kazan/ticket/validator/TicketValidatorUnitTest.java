package com.korur.oba.apps.kazan.ticket.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.board.entity.Board;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.sprint.entity.Sprint;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketExpiration;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketIncident;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.dojo.exception.enums.ExceptionInternalError;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.InternalServerErrorException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;

@ExtendWith(MockitoExtension.class)
class TicketValidatorUnitTest {

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private LoggingService loggingService;

    private TicketValidator ticketValidator;

    @BeforeEach
    void setUp() {
        ticketValidator = new TicketValidator(ticketRepository, loggingService);
    }

    private Ticket ticket(TicketType type, TicketStatus status) {
        return Ticket.builder().title("T").key("B-1").type(type).status(status).build();
    }

    private Ticket incident(TicketStatus status, String rca, String lessonsLearned) {
        Ticket ticket = ticket(TicketType.INCIDENT, status);
        ticket.setIncident(TicketIncident.builder().rca(rca).lessonsLearned(lessonsLearned).build());
        return ticket;
    }

    @Nested
    class EnsureBacklogTicketStatusAllowed {

        @ParameterizedTest
        @EnumSource(value = TicketStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "TODO")
        void topLevelBacklogTicket_nonTodoStatus_throwsValidationException(TicketStatus status) {
            // Arrange
            Ticket ticket = ticket(TicketType.FEATURE, status);

            // Act and Assert
            assertThatThrownBy(() -> ticketValidator.ensureBacklogTicketStatusAllowed(ticket))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_BACKLOG_STATUS.getCode());
                        assertThat(ex.getErrorValues())
                                .containsEntry(TicketConstant.FIELD_TICKET_KEY, "B-1")
                                .containsEntry(TicketConstant.FIELD_STATUS, status.name());
                    });
        }

        @Test
        void topLevelBacklogTicket_todoStatus_passes() {
            Ticket ticket = ticket(TicketType.FEATURE, TicketStatus.TODO);

            assertThatCode(() -> ticketValidator.ensureBacklogTicketStatusAllowed(ticket)).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @EnumSource(TicketStatus.class)
        void sprintTicket_anyStatus_passes(TicketStatus status) {
            Ticket ticket = ticket(TicketType.FEATURE, status);
            ticket.setSprint(Sprint.builder().name("S").build());

            assertThatCode(() -> ticketValidator.ensureBacklogTicketStatusAllowed(ticket)).doesNotThrowAnyException();
        }

        @ParameterizedTest
        @EnumSource(TicketStatus.class)
        void subTicketInBacklog_anyStatus_passes(TicketStatus status) {
            Ticket parent = ticket(TicketType.FEATURE, TicketStatus.TODO);
            Ticket subTicket = ticket(TicketType.FEATURE, status);
            subTicket.setParentTicket(parent);

            assertThatCode(() -> ticketValidator.ensureBacklogTicketStatusAllowed(subTicket)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Keeping a drill, incident or expiration of its own kind on update")
    class EnsureTicketKindUnchanged {

        @ParameterizedTest
        @CsvSource({"DRILL,FEATURE", "FEATURE,DRILL", "INCIDENT,BUG", "BUG,INCIDENT", "DRILL,INCIDENT",
                "EXPIRATION,BUG", "FEATURE,EXPIRATION", "DRILL,EXPIRATION"})
        @DisplayName("A type change into or out of DRILL, INCIDENT or EXPIRATION is refused with KAZ_VAL_115")
        void changeIntoOrOutOfFixedKind_throwsValidationException(TicketType storedType,
                                                                  TicketType requestedType) {
            // Act and Assert: the change is refused with its code.
            assertThatThrownBy(() -> ticketValidator.ensureTicketKindUnchanged(storedType, requestedType))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_KIND_FIXED.getCode());
                    });
        }

        @ParameterizedTest
        @CsvSource({"FEATURE,BUG", "FEATURE,TASK", "DRILL,DRILL", "INCIDENT,INCIDENT", "EXPIRATION,EXPIRATION"})
        @DisplayName("The same type, or a change between two types of none of these kinds, passes")
        void sameTypeOrOtherKinds_passes(TicketType storedType, TicketType requestedType) {
            // Act and Assert
            assertThatCode(() -> ticketValidator.ensureTicketKindUnchanged(storedType, requestedType))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest
        @EnumSource(value = TicketType.class, names = {"DRILL", "INCIDENT", "EXPIRATION", "FEATURE"})
        @DisplayName("An update that sends no type keeps the stored one and passes")
        void noTypeSent_passes(TicketType storedType) {
            // Act and Assert
            assertThatCode(() -> ticketValidator.ensureTicketKindUnchanged(storedType, null))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    class EnsureIncidentCanBeClosed {

        private void assertMissing(Ticket ticket, TicketStatus previous, List<String> expectedMissing) {
            assertThatThrownBy(() -> ticketValidator.ensureIncidentCanBeClosed(ticket, previous))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_INCIDENT_CLOSE_REQUIRES_RCA.getCode());
                        assertThat(ex.getErrorValues())
                                .containsEntry(TicketConstant.FIELD_TICKET_KEY, "B-1")
                                .containsEntry(TicketConstant.FIELD_MISSING_FIELDS, expectedMissing);
                    });
        }

        @Test
        @DisplayName("An incident without any incident details cannot close and misses both texts")
        void closing_noIncidentDetails_throwsBothMissing() {
            Ticket ticket = ticket(TicketType.INCIDENT, TicketStatus.DONE);

            assertMissing(ticket, TicketStatus.IN_PROGRESS,
                    List.of(TicketConstant.FIELD_RCA, TicketConstant.FIELD_LESSONS_LEARNED));
        }

        @Test
        void closing_nullRca_throwsMissingRca() {
            assertMissing(incident(TicketStatus.DONE, null, "lessons"), TicketStatus.IN_PROGRESS,
                    List.of(TicketConstant.FIELD_RCA));
        }

        @Test
        void closing_blankLessons_throwsMissingLessons() {
            assertMissing(incident(TicketStatus.DONE, "cause", ""), TicketStatus.IN_PROGRESS,
                    List.of(TicketConstant.FIELD_LESSONS_LEARNED));
        }

        @ParameterizedTest
        @ValueSource(strings = {" ", "   ", "\n\t"})
        void closing_whitespaceOnlyTexts_throwsMissingBoth(String whitespace) {
            assertMissing(incident(TicketStatus.DONE, whitespace, whitespace), TicketStatus.TODO,
                    List.of(TicketConstant.FIELD_RCA, TicketConstant.FIELD_LESSONS_LEARNED));
        }

        @Test
        void creatingDone_nullPreviousStatusWithoutTexts_throwsMissingBoth() {
            assertMissing(incident(TicketStatus.DONE, null, null), null,
                    List.of(TicketConstant.FIELD_RCA, TicketConstant.FIELD_LESSONS_LEARNED));
        }

        @Test
        void closing_bothTextsSet_passes() {
            Ticket ticket = incident(TicketStatus.DONE, "cause", "lessons");

            assertThatCode(() -> ticketValidator.ensureIncidentCanBeClosed(ticket, TicketStatus.IN_REVIEW))
                    .doesNotThrowAnyException();
        }

        @Test
        void alreadyDone_noTexts_passes() {
            Ticket ticket = incident(TicketStatus.DONE, null, null);

            assertThatCode(() -> ticketValidator.ensureIncidentCanBeClosed(ticket, TicketStatus.DONE))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest
        @EnumSource(value = TicketStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "DONE")
        void statusOtherThanDone_noTexts_passes(TicketStatus status) {
            Ticket ticket = incident(status, null, null);

            assertThatCode(() -> ticketValidator.ensureIncidentCanBeClosed(ticket, TicketStatus.TODO))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Asking whether an incident's review is written")
    class IsIncidentReviewWritten {

        @Test
        @DisplayName("An incident with both its RCA and its lessons learned has its review written")
        void bothTextsWritten_isTrue() {
            // Arrange: an incident with both texts.
            Ticket incident = incident(TicketStatus.IN_REVIEW, "cause", "lessons");

            // Act: ask whether its review is written.
            boolean reviewWritten = ticketValidator.isIncidentReviewWritten(incident, UUID.randomUUID());

            // Assert: the review is written.
            assertThat(reviewWritten).isTrue();
        }

        @Test
        @DisplayName("An incident without any incident details has no written review")
        void noIncidentDetails_isFalse() {
            // Arrange: an incident whose incident details are all empty, so Hibernate loads them as null.
            Ticket incident = ticket(TicketType.INCIDENT, TicketStatus.IN_REVIEW);

            // Act: ask whether its review is written.
            boolean reviewWritten = ticketValidator.isIncidentReviewWritten(incident, UUID.randomUUID());

            // Assert: the review is not written.
            assertThat(reviewWritten).isFalse();
        }

        @Test
        @DisplayName("An incident without its RCA has no written review")
        void rcaMissing_isFalse() {
            // Arrange: an incident with lessons learned but no RCA.
            Ticket incident = incident(TicketStatus.IN_REVIEW, null, "lessons");

            // Act: ask whether its review is written.
            boolean reviewWritten = ticketValidator.isIncidentReviewWritten(incident, UUID.randomUUID());

            // Assert: the review is not written.
            assertThat(reviewWritten).isFalse();
        }

        @ParameterizedTest
        @ValueSource(strings = {"", " ", "\n\t"})
        @DisplayName("An incident whose lessons learned is empty or only whitespace has no written review")
        void lessonsLearnedBlank_isFalse(String blank) {
            // Arrange: an incident with an RCA and blank lessons learned.
            Ticket incident = incident(TicketStatus.IN_REVIEW, "cause", blank);

            // Act: ask whether its review is written.
            boolean reviewWritten = ticketValidator.isIncidentReviewWritten(incident, UUID.randomUUID());

            // Assert: the review is not written.
            assertThat(reviewWritten).isFalse();
        }
    }

    @Nested
    @DisplayName("Asking whether a backlog ticket's board runs an ACTIVE sprint to finish it in")
    class IsBoardRunningAnActiveSprint {

        @Test
        @DisplayName("A board with an ACTIVE sprint lets an agent's run finish its backlog ticket")
        void activeSprintFound_isTrue() {
            // Arrange: a backlog ticket whose board runs an ACTIVE sprint.
            Ticket backlogTicket = aBacklogTicketOnABoard();
            Sprint startedFirst = Sprint.builder().build();

            // Act: ask whether the board runs an ACTIVE sprint.
            boolean boardRunsAnActiveSprint =
                    ticketValidator.isBoardRunningAnActiveSprint(startedFirst, backlogTicket, UUID.randomUUID());

            // Assert: it does.
            assertThat(boardRunsAnActiveSprint).isTrue();
        }

        @Test
        @DisplayName("A board without an ACTIVE sprint keeps its backlog ticket from being finished by an agent's run")
        void noActiveSprint_isFalse() {
            // Arrange: a backlog ticket whose board runs no ACTIVE sprint.
            Ticket backlogTicket = aBacklogTicketOnABoard();

            // Act: ask whether the board runs an ACTIVE sprint.
            boolean boardRunsAnActiveSprint =
                    ticketValidator.isBoardRunningAnActiveSprint(null, backlogTicket, UUID.randomUUID());

            // Assert: it does not.
            assertThat(boardRunsAnActiveSprint).isFalse();
        }
    }

    @Nested
    @DisplayName("Asking whether a resolved backlog incident's board runs an ACTIVE sprint to close it in")
    class IsBoardRunningAnActiveSprintToCloseIn {

        @Test
        @DisplayName("A board with an ACTIVE sprint lets oba close its resolved backlog incident")
        void activeSprintFound_isTrue() {
            // Arrange: a backlog ticket whose board runs an ACTIVE sprint.
            Ticket backlogTicket = aBacklogTicketOnABoard();
            Sprint startedFirst = Sprint.builder().build();

            // Act: ask whether the board runs an ACTIVE sprint.
            boolean boardRunsAnActiveSprint =
                    ticketValidator.isBoardRunningAnActiveSprintToCloseIn(startedFirst, backlogTicket);

            // Assert: it does.
            assertThat(boardRunsAnActiveSprint).isTrue();
        }

        @Test
        @DisplayName("A board without an ACTIVE sprint keeps its resolved backlog incident open")
        void noActiveSprint_isFalse() {
            // Arrange: a backlog ticket whose board runs no ACTIVE sprint.
            Ticket backlogTicket = aBacklogTicketOnABoard();

            // Act: ask whether the board runs an ACTIVE sprint.
            boolean boardRunsAnActiveSprint = ticketValidator.isBoardRunningAnActiveSprintToCloseIn(null, backlogTicket);

            // Assert: it does not.
            assertThat(boardRunsAnActiveSprint).isFalse();
        }
    }

    @Nested
    @DisplayName("Checking that an update names the stored version")
    class EnsureVersion {

        @Test
        @DisplayName("An update that names the stored version passes")
        void versionEqualsStoredVersion_passes() {
            // Arrange: a ticket stored at version 4.
            Ticket ticket = ticket(TicketType.FEATURE, TicketStatus.TODO);
            ticket.setVersion(4L);

            // Act and Assert: an update naming version 4 passes the check.
            assertThatCode(() -> ticketValidator.ensureVersion(ticket, 4L)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An update that names an older version is refused as outdated")
        void staleVersion_throwsConflictWithTheOutdatedVersionCode() {
            // Arrange: a ticket stored at version 5.
            Ticket ticket = ticket(TicketType.FEATURE, TicketStatus.TODO);
            ticket.setVersion(5L);

            // Act and Assert: an update naming version 4 is refused with the outdated version code.
            assertThatThrownBy(() -> ticketValidator.ensureVersion(ticket, 4L))
                    .isInstanceOfSatisfying(ConflictException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.STA_TICKET_VERSION_OUTDATED.getCode()));
        }

        @Test
        @DisplayName("An update that names a version newer than the stored one is refused")
        void versionFromTheFuture_throwsConflict() {
            // Arrange: a ticket stored at version 5.
            Ticket ticket = ticket(TicketType.FEATURE, TicketStatus.TODO);
            ticket.setVersion(5L);

            // Act and Assert: an update naming version 6 is refused with a conflict.
            assertThatThrownBy(() -> ticketValidator.ensureVersion(ticket, 6L))
                    .isInstanceOf(ConflictException.class);
        }
    }

    @Nested
    @DisplayName("Finding the live ticket an agent is to be put on")
    class EnsureLiveTicketFound {

        @Test
        @DisplayName("A ticket the organization has is handed back")
        void ticketFound_isReturned() {
            // Arrange: the organization has the ticket.
            Ticket ticket = ticket(TicketType.FEATURE, TicketStatus.TODO);

            // Act: ensure it is there.
            Ticket found = ticketValidator.ensureLiveTicketFound(Optional.of(ticket), UUID.randomUUID());

            // Assert: the same ticket comes back.
            assertThat(found).isSameAs(ticket);
        }

        @Test
        @DisplayName("A ticket the organization does not have is refused as not found")
        void noTicket_throwsTicketNotFound() {
            // Act and Assert: the missing ticket is refused with the not found code.
            assertThatThrownBy(() -> ticketValidator.ensureLiveTicketFound(Optional.empty(), UUID.randomUUID()))
                    .isInstanceOfSatisfying(NotFoundException.class, (NotFoundException ex) ->
                            assertThat(ex.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.NOT_TICKET_FOUND.getCode()));
        }
    }

    @Nested
    @DisplayName("Letting an agent take only its own free ticket")
    class EnsureUnassignedTicketOfAgent {

        private final UUID agentUserId = UUID.randomUUID();

        // A ticket this user made.
        private Ticket aTicketMadeBy(UUID creatorUserId, UserKind creatorKind) {
            Ticket ticket = ticket(TicketType.FEATURE, TicketStatus.TODO);
            ticket.setCreatedBy(User.builder().id(creatorUserId).kind(creatorKind).build());
            return ticket;
        }

        @Test
        @DisplayName("The agent's own ticket with nobody on it passes")
        void ownFreeTicket_passes() {
            // Arrange: the agent made the ticket.
            Ticket ticket = aTicketMadeBy(agentUserId, UserKind.AGENT);

            // Act and Assert: it passes.
            assertThatCode(() -> ticketValidator.ensureUnassignedTicketOfAgent(ticket, agentUserId, false))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("The first drill and the first expiration ticket the agent made pass")
        void ownFirstDrillOrExpirationTicket_passes() {
            // Arrange: the agent made a drill and an expiration ticket that follow no earlier one.
            Ticket drillTicket = aTicketMadeBy(agentUserId, UserKind.AGENT);
            drillTicket.setDrill(TicketDrill.builder().build());
            Ticket expirationTicket = aTicketMadeBy(agentUserId, UserKind.AGENT);
            expirationTicket.setExpiration(TicketExpiration.builder().build());

            // Act and Assert: both pass.
            assertThatCode(() -> ticketValidator.ensureUnassignedTicketOfAgent(drillTicket, agentUserId, false))
                    .doesNotThrowAnyException();
            assertThatCode(() -> ticketValidator.ensureUnassignedTicketOfAgent(expirationTicket, agentUserId, false))
                    .doesNotThrowAnyException();
        }

        @ParameterizedTest
        @EnumSource(UserKind.class)
        @DisplayName("A ticket a person or another agent made is refused")
        void ticketOfAnotherUser_throwsUnexpected(UserKind creatorKind) {
            // Arrange: somebody else made the ticket.
            Ticket ticket = aTicketMadeBy(UUID.randomUUID(), creatorKind);

            // Act and Assert: it is refused as a server failure, not as a client's mistake.
            assertThatThrownBy(() -> ticketValidator.ensureUnassignedTicketOfAgent(ticket, agentUserId, false))
                    .isInstanceOfSatisfying(InternalServerErrorException.class, (InternalServerErrorException ex) ->
                            assertThat(ex.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode()));
        }

        @Test
        @DisplayName("A ticket a system actor made is refused")
        void ticketOfASystemActor_throwsUnexpected() {
            // Arrange: the ticket has no creating user.
            Ticket ticket = ticket(TicketType.INCIDENT, TicketStatus.TODO);

            // Act and Assert: it is refused as a server failure, not as a client's mistake.
            assertThatThrownBy(() -> ticketValidator.ensureUnassignedTicketOfAgent(ticket, agentUserId, false))
                    .isInstanceOfSatisfying(InternalServerErrorException.class, (InternalServerErrorException ex) ->
                            assertThat(ex.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode()));
        }

        @Test
        @DisplayName("The agent's own ticket that has an assignee is refused")
        void assignedTicket_throwsUnexpected() {
            // Arrange: the agent made the ticket, and somebody is on it.
            Ticket ticket = aTicketMadeBy(agentUserId, UserKind.AGENT);

            // Act and Assert: it is refused as a server failure, not as a client's mistake.
            assertThatThrownBy(() -> ticketValidator.ensureUnassignedTicketOfAgent(ticket, agentUserId, true))
                    .isInstanceOfSatisfying(InternalServerErrorException.class, (InternalServerErrorException ex) ->
                            assertThat(ex.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode()));
        }

        @Test
        @DisplayName("The next ticket of a repeated drill is refused, since its creator is copied")
        void nextDrillTicket_throwsUnexpected() {
            // Arrange: the ticket carries the agent as creator and follows an earlier drill.
            Ticket ticket = aTicketMadeBy(agentUserId, UserKind.AGENT);
            ticket.setDrill(TicketDrill.builder().previousTicketId(UUID.randomUUID()).build());

            // Act and Assert: it is refused as a server failure, not as a client's mistake.
            assertThatThrownBy(() -> ticketValidator.ensureUnassignedTicketOfAgent(ticket, agentUserId, false))
                    .isInstanceOfSatisfying(InternalServerErrorException.class, (InternalServerErrorException ex) ->
                            assertThat(ex.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode()));
        }

        @Test
        @DisplayName("The next ticket of a renewed expiration is refused, since its creator is copied")
        void nextExpirationTicket_throwsUnexpected() {
            // Arrange: the ticket carries the agent as creator and follows an earlier expiration.
            Ticket ticket = aTicketMadeBy(agentUserId, UserKind.AGENT);
            ticket.setExpiration(TicketExpiration.builder().previousTicketId(UUID.randomUUID()).build());

            // Act and Assert: it is refused as a server failure, not as a client's mistake.
            assertThatThrownBy(() -> ticketValidator.ensureUnassignedTicketOfAgent(ticket, agentUserId, false))
                    .isInstanceOfSatisfying(InternalServerErrorException.class, (InternalServerErrorException ex) ->
                            assertThat(ex.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode()));
        }
    }

    @Nested
    @DisplayName("Putting only an agent of the organization on a ticket")
    class EnsureAgentOfOrganization {

        @Test
        @DisplayName("An agent of the organization is handed back")
        void agentFound_isReturned() {
            // Arrange: the id names an agent of the organization.
            User agent = User.builder().id(UUID.randomUUID()).kind(UserKind.AGENT).build();

            // Act: ensure it is one.
            User found = ticketValidator.ensureAgentOfOrganization(Optional.of(agent), UUID.randomUUID(),
                    agent.getId());

            // Assert: the same agent comes back.
            assertThat(found).isSameAs(agent);
        }

        @Test
        @DisplayName("An id that names no agent of the organization is refused")
        void noAgent_throwsUnexpected() {
            // Act and Assert: the missing agent is refused as a server failure.
            assertThatThrownBy(() -> ticketValidator.ensureAgentOfOrganization(Optional.empty(), UUID.randomUUID(),
                    UUID.randomUUID()))
                    .isInstanceOfSatisfying(InternalServerErrorException.class, (InternalServerErrorException ex) ->
                            assertThat(ex.getErrorCode()).isEqualTo(ExceptionInternalError.UNEXPECTED.getCode()));
        }
    }

    /** A top-level backlog ticket in TODO on a stored board. */
    private Ticket aBacklogTicketOnABoard() {
        Board board = Board.builder().name("Board").prefix("B").build();
        board.setId(UUID.randomUUID());
        Ticket backlogTicket = ticket(TicketType.FEATURE, TicketStatus.TODO);
        backlogTicket.setId(UUID.randomUUID());
        backlogTicket.setBoard(board);
        return backlogTicket;
    }
}
