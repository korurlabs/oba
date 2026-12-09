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
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketDrillRequest;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class TicketDrillValidatorUnitTest {

    @Mock
    private RunbookQueryService runbookQueryService;

    @Mock
    private LoggingService loggingService;

    private TicketDrillValidator ticketDrillValidator;

    private final UUID organizationId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        ticketDrillValidator = new TicketDrillValidator(runbookQueryService, loggingService);
    }

    private static TicketDrillRequest procedureTest() {
        return new TicketDrillRequest(TicketDrillType.PROCEDURE_TEST, UUID.randomUUID(), 6, null, null, null, null,
                null);
    }

    private static TicketDrillRequest chaosExperiment() {
        return new TicketDrillRequest(TicketDrillType.CHAOS_EXPERIMENT, null, 3, "Checkout stays up",
                "API pods in staging", "Kill one pod", "Error rate above 5%", "Scale back to three pods");
    }

    @Nested
    @DisplayName("Checking that the drill details fit the ticket type")
    class EnsureDrillDetailsMatchType {

        @ParameterizedTest
        @EnumSource(value = TicketType.class, mode = EnumSource.Mode.EXCLUDE, names = "DRILL")
        @DisplayName("A ticket of another type with drill details is refused")
        void otherTypeWithDrillDetails_throwsDrillNotAllowed(TicketType type) {
            // Arrange: drill details on a ticket that is no DRILL ticket.
            TicketDrillRequest drill = procedureTest();

            // Act and Assert: the write is refused naming the type.
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillDetailsMatchType(type, drill, null))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_NOT_ALLOWED.getCode());
                        assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_TYPE, type.name());
                    });
        }

        @Test
        @DisplayName("A ticket of another type without drill details passes")
        void otherTypeWithoutDrillDetails_passes() {
            // Act and Assert
            assertThatCode(() -> ticketDrillValidator.ensureDrillDetailsMatchType(TicketType.BUG, null, null))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A new DRILL ticket without drill details is refused")
        void drillWithoutDetails_throwsDrillRequired() {
            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillDetailsMatchType(TicketType.DRILL, null, null))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_REQUIRED.getCode()));
        }

        @Test
        @DisplayName("A DRILL ticket whose drill details lack a type is refused")
        void drillWithoutType_throwsDrillRequired() {
            // Arrange: drill details without their type.
            TicketDrillRequest drill = new TicketDrillRequest(null, UUID.randomUUID(), null, null, null, null, null,
                    null);

            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillDetailsMatchType(TicketType.DRILL, drill, null))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_REQUIRED.getCode()));
        }

        @Test
        @DisplayName("A chaos experiment without a runbook has all this check asks for")
        void chaosWithoutRunbook_passes() {
            // Act and Assert: the runbook is decided by the type, in ensureDrillFieldsMatchType.
            assertThatCode(() -> ticketDrillValidator.ensureDrillDetailsMatchType(TicketType.DRILL,
                    chaosExperiment(), null)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("An update of a DRILL ticket that leaves the drill details out keeps the stored ones")
        void drillUpdateWithoutDetails_keepsStored() {
            // Arrange
            TicketDrill stored = TicketDrill.builder().type(TicketDrillType.PROCEDURE_TEST)
                    .runbookId(UUID.randomUUID()).build();

            // Act and Assert
            assertThatCode(() -> ticketDrillValidator.ensureDrillDetailsMatchType(TicketType.DRILL, null, stored))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Checking the drill fields against the drill type")
    class EnsureDrillFieldsMatchType {

        @Test
        @DisplayName("A procedure test with its runbook and no experiment field passes")
        void procedureTestWithRunbook_passes() {
            // Act and Assert
            assertThatCode(() -> ticketDrillValidator.ensureDrillFieldsMatchType(procedureTest()))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A procedure test without a runbook is refused naming runbookId")
        void procedureTestWithoutRunbook_throwsFieldsRequired() {
            // Arrange
            TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.PROCEDURE_TEST, null, null, null, null,
                    null, null, null);

            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillFieldsMatchType(drill))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_FIELDS_REQUIRED.getCode());
                        assertThat(ex.getErrorValues())
                                .containsEntry(TicketConstant.FIELD_TYPE, "PROCEDURE_TEST")
                                .containsEntry(TicketConstant.FIELD_FIELDS, List.of(TicketConstant.FIELD_RUNBOOK_ID));
                    });
        }

        @ParameterizedTest
        @ValueSource(strings = {"hypothesis", "scope", "allowedFaults", "abortConditions", "rollback"})
        @DisplayName("A procedure test with one experiment field is refused naming that field")
        void procedureTestWithExperimentField_throwsFieldsNotAllowed(String field) {
            // Arrange: a procedure test that sends one experiment field.
            TicketDrillRequest drill = withOneExperimentField(field, "Something");

            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillFieldsMatchType(drill))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_FIELDS_NOT_ALLOWED.getCode());
                        assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_FIELDS, List.of(field));
                    });
        }

        @Test
        @DisplayName("A procedure test with a blank experiment field is refused too, never silently dropped")
        void procedureTestWithBlankExperimentField_throwsFieldsNotAllowed() {
            // Arrange
            TicketDrillRequest drill = withOneExperimentField("scope", " ");

            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillFieldsMatchType(drill))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_FIELDS_NOT_ALLOWED.getCode()));
        }

        @Test
        @DisplayName("A chaos experiment with its five fields and no runbook passes")
        void chaosExperimentComplete_passes() {
            // Act and Assert
            assertThatCode(() -> ticketDrillValidator.ensureDrillFieldsMatchType(chaosExperiment()))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A chaos experiment with a runbook is refused naming runbookId")
        void chaosExperimentWithRunbook_throwsFieldsNotAllowed() {
            // Arrange
            TicketDrillRequest chaos = chaosExperiment();
            TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.CHAOS_EXPERIMENT, UUID.randomUUID(),
                    null, chaos.hypothesis(), chaos.scope(), chaos.allowedFaults(), chaos.abortConditions(),
                    chaos.rollback());

            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillFieldsMatchType(drill))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_FIELDS_NOT_ALLOWED.getCode());
                        assertThat(ex.getErrorValues())
                                .containsEntry(TicketConstant.FIELD_TYPE, "CHAOS_EXPERIMENT")
                                .containsEntry(TicketConstant.FIELD_FIELDS, List.of(TicketConstant.FIELD_RUNBOOK_ID));
                    });
        }

        @ParameterizedTest
        @ValueSource(strings = {"hypothesis", "scope", "allowedFaults", "abortConditions", "rollback"})
        @DisplayName("A chaos experiment missing or blanking one field is refused naming that field")
        void chaosExperimentWithoutOneField_throwsFieldsRequiredNamingIt(String field) {
            // Arrange: the complete experiment with one field blanked, then the same with it removed.
            TicketDrillRequest complete = chaosExperiment();
            for (String value : new String[] {null, " "}) {
                TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.CHAOS_EXPERIMENT, null, null,
                        pick("hypothesis", field, value, complete.hypothesis()),
                        pick("scope", field, value, complete.scope()),
                        pick("allowedFaults", field, value, complete.allowedFaults()),
                        pick("abortConditions", field, value, complete.abortConditions()),
                        pick("rollback", field, value, complete.rollback()));

                // Act and Assert
                assertThatThrownBy(() -> ticketDrillValidator.ensureDrillFieldsMatchType(drill))
                        .isInstanceOfSatisfying(ValidationException.class, ex -> {
                            assertThat(ex.getErrorCode())
                                    .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_FIELDS_REQUIRED.getCode());
                            assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_FIELDS, List.of(field));
                        });
            }
        }

        private String pick(String name, String field, String replacement, String stored) {
            return name.equals(field) ? replacement : stored;
        }

        @Test
        @DisplayName("A chaos experiment missing fields is refused naming all of them, blank ones included")
        void chaosExperimentMissingSeveral_throwsFieldsRequiredNamingAll() {
            // Arrange: the scope is blank and the rollback is missing.
            TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.CHAOS_EXPERIMENT, null, null,
                    "Checkout stays up", "  ", "Kill one pod", "Error rate above 5%", null);

            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillFieldsMatchType(drill))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_FIELDS_REQUIRED.getCode());
                        assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_FIELDS,
                                List.of(TicketConstant.FIELD_SCOPE, TicketConstant.FIELD_ROLLBACK));
                    });
        }

        @Test
        @DisplayName("A chaos experiment missing a field and sending a runbook is refused for the missing field first")
        void chaosExperimentMissingAndForbidden_throwsFieldsRequired() {
            // Arrange
            TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.CHAOS_EXPERIMENT, UUID.randomUUID(),
                    null, null, "Staging", "Kill one pod", "Errors", "Restart");

            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillFieldsMatchType(drill))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorValues())
                            .containsEntry(TicketConstant.FIELD_FIELDS, List.of(TicketConstant.FIELD_HYPOTHESIS)));
        }

        @Test
        @DisplayName("A write without drill details is left to the drill details check")
        void noDrill_passes() {
            // Act and Assert
            assertThatCode(() -> ticketDrillValidator.ensureDrillFieldsMatchType(null)).doesNotThrowAnyException();
        }

        /**
         * A procedure test with its runbook that also sends one experiment field.
         */
        private TicketDrillRequest withOneExperimentField(String field, String value) {
            String hypothesis = null;
            String scope = null;
            String allowedFaults = null;
            String abortConditions = null;
            String rollback = null;
            if (field.equals(TicketConstant.FIELD_HYPOTHESIS)) {
                hypothesis = value;
            } else if (field.equals(TicketConstant.FIELD_SCOPE)) {
                scope = value;
            } else if (field.equals(TicketConstant.FIELD_ALLOWED_FAULTS)) {
                allowedFaults = value;
            } else if (field.equals(TicketConstant.FIELD_ABORT_CONDITIONS)) {
                abortConditions = value;
            } else {
                rollback = value;
            }
            return new TicketDrillRequest(TicketDrillType.PROCEDURE_TEST, UUID.randomUUID(), null, hypothesis, scope,
                    allowedFaults, abortConditions, rollback);
        }
    }

    @Nested
    @DisplayName("Checking the drill's runbook")
    class EnsureRunbookUsable {

        @Test
        @DisplayName("A runbook that is no live runbook of the organization is refused")
        void runbookNotLive_throwsRunbookNotFound() {
            // Arrange: the runbook is not among the organization's live runbooks.
            TicketDrillRequest drill = procedureTest();
            when(runbookQueryService.getKeysByIds(organizationId, List.of(drill.runbookId()))).thenReturn(Map.of());

            // Act and Assert: the write is refused naming the runbook.
            assertThatThrownBy(() -> ticketDrillValidator.ensureRunbookUsable(organizationId, drill))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_RUNBOOK_NOT_FOUND.getCode());
                        assertThat(ex.getErrorValues())
                                .containsEntry(TicketConstant.FIELD_RUNBOOK_ID, drill.runbookId());
                    });
        }

        @Test
        @DisplayName("A live runbook of the organization passes without loading the runbook")
        void liveRunbook_passes() {
            // Arrange: the runbook is live in the organization.
            TicketDrillRequest drill = procedureTest();
            when(runbookQueryService.getKeysByIds(organizationId, List.of(drill.runbookId())))
                    .thenReturn(Map.of(drill.runbookId(), "KRBK-01"));

            // Act and Assert
            assertThatCode(() -> ticketDrillValidator.ensureRunbookUsable(organizationId, drill))
                    .doesNotThrowAnyException();
            verify(runbookQueryService, never()).getEntityById(any(), any());
        }

        @Test
        @DisplayName("A write without drill details names no runbook and reads none")
        void noDrill_readsNoRunbook() {
            // Act
            ticketDrillValidator.ensureRunbookUsable(organizationId, null);

            // Assert
            verifyNoInteractions(runbookQueryService);
        }

        @Test
        @DisplayName("A chaos experiment names no runbook and reads none")
        void chaosExperiment_readsNoRunbook() {
            // Act
            ticketDrillValidator.ensureRunbookUsable(organizationId, chaosExperiment());

            // Assert
            verifyNoInteractions(runbookQueryService);
        }
    }
}
