package com.korur.oba.apps.kazan.ticket.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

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
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.ticket.repository.TicketRepository;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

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
        ticket.setRca(rca);
        ticket.setLessonsLearned(lessonsLearned);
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

        @ParameterizedTest
        @EnumSource(TicketStatus.class)
        @DisplayName("A drill ticket in the backlog may take any status, because its agent run moves it")
        void topLevelBacklogDrillTicket_anyStatus_passes(TicketStatus status) {
            // Arrange
            Ticket ticket = ticket(TicketType.DRILL, status);

            // Act and Assert
            assertThatCode(() -> ticketValidator.ensureBacklogTicketStatusAllowed(ticket)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Refusing the DRILL type on a person's ticket write")
    class EnsureDrillTypeNotChanged {

        @Test
        @DisplayName("Creating a ticket of type DRILL is refused")
        void createWithDrill_throwsValidationException() {
            // Act and Assert
            assertThatThrownBy(() -> ticketValidator.ensureDrillTypeNotChanged(TicketType.DRILL, null))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_TYPE_NOT_SETTABLE.getCode());
                        assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_TYPE, "DRILL");
                    });
        }

        @Test
        @DisplayName("Turning a ticket into a DRILL ticket is refused")
        void updateToDrill_throwsValidationException() {
            // Act and Assert
            assertThatThrownBy(() -> ticketValidator.ensureDrillTypeNotChanged(TicketType.DRILL, TicketType.BUG))
                    .isInstanceOf(ValidationException.class);
        }

        @ParameterizedTest
        @EnumSource(value = TicketType.class, mode = EnumSource.Mode.EXCLUDE, names = "DRILL")
        @DisplayName("Giving a DRILL ticket another type is refused")
        void drillTicketToOtherType_throwsValidationException(TicketType requested) {
            // Act and Assert
            assertThatThrownBy(() -> ticketValidator.ensureDrillTypeNotChanged(requested, TicketType.DRILL))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_TYPE_NOT_SETTABLE.getCode()));
        }

        @Test
        @DisplayName("Sending a DRILL ticket's own type back is no change and passes")
        void drillTicketKeepsDrill_passes() {
            // Act and Assert
            assertThatCode(() -> ticketValidator.ensureDrillTypeNotChanged(TicketType.DRILL, TicketType.DRILL))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A write without a type keeps a DRILL ticket's type and passes")
        void noTypeSent_passes() {
            // Act and Assert
            assertThatCode(() -> ticketValidator.ensureDrillTypeNotChanged(null, TicketType.DRILL))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Changing between other types passes")
        void otherTypes_passes() {
            // Act and Assert
            assertThatCode(() -> ticketValidator.ensureDrillTypeNotChanged(TicketType.BUG, TicketType.FEATURE))
                    .doesNotThrowAnyException();
            assertThatCode(() -> ticketValidator.ensureDrillTypeNotChanged(TicketType.FEATURE, null))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Refusing a second open ticket of a drill")
    class EnsureDrillHasNoOpenTicket {

        @Test
        @DisplayName("A drill with a ticket that is not DONE gets no second one, and the refusal names the open ticket")
        void openTicketExists_throwsConflictWithItsKey() {
            // Arrange
            UUID drillId = UUID.randomUUID();
            Ticket openTicket = ticket(TicketType.DRILL, TicketStatus.IN_PROGRESS);
            when(ticketRepository.findFirstByDrillIdAndStatusNot(drillId, TicketStatus.DONE))
                    .thenReturn(Optional.of(openTicket));

            // Act and Assert
            assertThatThrownBy(() -> ticketValidator.ensureDrillHasNoOpenTicket(drillId))
                    .isInstanceOfSatisfying(ConflictException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.STA_DRILL_HAS_OPEN_TICKET.getCode());
                        assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_OPEN_TICKET_KEY, "B-1");
                    });
        }

        @Test
        @DisplayName("A drill without an open ticket passes")
        void noOpenTicket_passes() {
            // Arrange
            UUID drillId = UUID.randomUUID();
            when(ticketRepository.findFirstByDrillIdAndStatusNot(drillId, TicketStatus.DONE))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThatCode(() -> ticketValidator.ensureDrillHasNoOpenTicket(drillId)).doesNotThrowAnyException();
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
