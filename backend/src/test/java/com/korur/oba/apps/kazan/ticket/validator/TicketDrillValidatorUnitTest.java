package com.korur.oba.apps.kazan.ticket.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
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
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.runbook.service.RunbookQueryService;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketDrillRequest;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillOutcome;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;
import com.korur.oba.apps.kazan.ticket.enums.TicketStatus;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class TicketDrillValidatorUnitTest {

    @Mock
    private RunbookQueryService runbookQueryService;

    @Mock
    private PlaybookQueryService playbookQueryService;

    @Mock
    private LoggingService loggingService;

    private TicketDrillValidator ticketDrillValidator;

    private final UUID organizationId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        ticketDrillValidator = new TicketDrillValidator(runbookQueryService, playbookQueryService, loggingService);
    }

    private static TicketDrillRequest responseExercise(UUID playbookId) {
        return new TicketDrillRequest(TicketDrillType.RESPONSE_EXERCISE, null, playbookId, 12, null, null, null, null,
                null, null, null, null);
    }

    private static TicketDrillRequest chaosExperimentUnder(UUID playbookId) {
        TicketDrillRequest chaos = chaosExperiment();
        return new TicketDrillRequest(TicketDrillType.CHAOS_EXPERIMENT, null, playbookId, chaos.intervalMonths(),
                chaos.hypothesis(), chaos.scope(), chaos.allowedFaults(), chaos.abortConditions(), chaos.rollback(),
                null, null, null);
    }

    private static TicketDrillRequest procedureTest() {
        return new TicketDrillRequest(TicketDrillType.PROCEDURE_TEST, UUID.randomUUID(), null, 6, null, null, null, null,
                null, null, null, null);
    }

    private static TicketDrillRequest chaosExperiment() {
        return new TicketDrillRequest(TicketDrillType.CHAOS_EXPERIMENT, null, null, 3, "Checkout stays up",
                "API pods in staging", "Kill one pod", "Error rate above 5%", "Scale back to three pods",
                null, null, null);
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
            TicketDrillRequest drill = new TicketDrillRequest(null, UUID.randomUUID(), null, null, null, null, null, null,
                    null,
                null, null, null);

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
            TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.PROCEDURE_TEST, null, null, null, null, null,
                    null, null, null,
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
            TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.CHAOS_EXPERIMENT, UUID.randomUUID(), null,
                    null, chaos.hypothesis(), chaos.scope(), chaos.allowedFaults(), chaos.abortConditions(),
                    chaos.rollback(),
                null, null, null);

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
                TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.CHAOS_EXPERIMENT, null, null, null,
                        pick("hypothesis", field, value, complete.hypothesis()),
                        pick("scope", field, value, complete.scope()),
                        pick("allowedFaults", field, value, complete.allowedFaults()),
                        pick("abortConditions", field, value, complete.abortConditions()),
                        pick("rollback", field, value, complete.rollback()),
                null, null, null);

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
            TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.CHAOS_EXPERIMENT, null, null, null,
                    "Checkout stays up", "  ", "Kill one pod", "Error rate above 5%", null,
                null, null, null);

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
            TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.CHAOS_EXPERIMENT, UUID.randomUUID(), null,
                    null, null, "Staging", "Kill one pod", "Errors", "Restart",
                null, null, null);

            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillFieldsMatchType(drill))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorValues())
                            .containsEntry(TicketConstant.FIELD_FIELDS, List.of(TicketConstant.FIELD_HYPOTHESIS)));
        }

        @Test
        @DisplayName("A procedure test with a playbook is refused naming playbookId")
        void procedureTestWithPlaybook_throwsFieldsNotAllowed() {
            // Arrange: a procedure test that also names a playbook.
            TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.PROCEDURE_TEST, UUID.randomUUID(),
                    UUID.randomUUID(), null, null, null, null, null, null,
                null, null, null);

            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillFieldsMatchType(drill))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_FIELDS_NOT_ALLOWED.getCode());
                        assertThat(ex.getErrorValues())
                                .containsEntry(TicketConstant.FIELD_TYPE, "PROCEDURE_TEST")
                                .containsEntry(TicketConstant.FIELD_FIELDS, List.of(TicketConstant.FIELD_PLAYBOOK_ID));
                    });
        }

        @Test
        @DisplayName("A response exercise with its playbook and nothing else passes")
        void responseExerciseWithPlaybook_passes() {
            // Act and Assert
            assertThatCode(() -> ticketDrillValidator.ensureDrillFieldsMatchType(responseExercise(UUID.randomUUID())))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A response exercise without a playbook is refused naming playbookId")
        void responseExerciseWithoutPlaybook_throwsFieldsRequired() {
            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillFieldsMatchType(responseExercise(null)))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_FIELDS_REQUIRED.getCode());
                        assertThat(ex.getErrorValues())
                                .containsEntry(TicketConstant.FIELD_TYPE, "RESPONSE_EXERCISE")
                                .containsEntry(TicketConstant.FIELD_FIELDS, List.of(TicketConstant.FIELD_PLAYBOOK_ID));
                    });
        }

        @Test
        @DisplayName("A response exercise with a runbook and an experiment field is refused naming both")
        void responseExerciseWithRunbookAndExperimentField_throwsFieldsNotAllowed() {
            // Arrange: a response exercise that also names a runbook and a hypothesis.
            TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.RESPONSE_EXERCISE, UUID.randomUUID(),
                    UUID.randomUUID(), null, "Checkout stays up", null, null, null, null,
                null, null, null);

            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillFieldsMatchType(drill))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_FIELDS_NOT_ALLOWED.getCode());
                        assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_FIELDS,
                                List.of(TicketConstant.FIELD_RUNBOOK_ID, TicketConstant.FIELD_HYPOTHESIS));
                    });
        }

        @Test
        @DisplayName("A chaos experiment may name a playbook as the response under test")
        void chaosExperimentWithPlaybook_passes() {
            // Act and Assert
            assertThatCode(() -> ticketDrillValidator.ensureDrillFieldsMatchType(
                    chaosExperimentUnder(UUID.randomUUID()))).doesNotThrowAnyException();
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
            return new TicketDrillRequest(TicketDrillType.PROCEDURE_TEST, UUID.randomUUID(), null, null, hypothesis, scope,
                    allowedFaults, abortConditions, rollback,
                null, null, null);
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

    @Nested
    @DisplayName("Checking the drill's playbook")
    class EnsurePlaybookUsable {

        @Test
        @DisplayName("A playbook that is no live playbook of the organization is refused")
        void playbookNotLive_throwsPlaybookNotFound() {
            // Arrange: the playbook is not among the organization's live playbooks.
            UUID playbookId = UUID.randomUUID();
            when(playbookQueryService.getKeysByIds(organizationId, List.of(playbookId))).thenReturn(Map.of());

            // Act and Assert: the write is refused naming the playbook.
            assertThatThrownBy(() -> ticketDrillValidator.ensurePlaybookUsable(organizationId,
                    responseExercise(playbookId)))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_PLAYBOOK_NOT_FOUND.getCode());
                        assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_PLAYBOOK_ID, playbookId);
                    });
        }

        @Test
        @DisplayName("A live playbook of the organization passes, also as a chaos experiment's response under test")
        void livePlaybook_passes() {
            // Arrange: the playbook is live in the organization.
            UUID playbookId = UUID.randomUUID();
            when(playbookQueryService.getKeysByIds(organizationId, List.of(playbookId)))
                    .thenReturn(Map.of(playbookId, "KPBK-01"));

            // Act and Assert
            assertThatCode(() -> ticketDrillValidator.ensurePlaybookUsable(organizationId,
                    chaosExperimentUnder(playbookId))).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A drill that names no playbook reads none")
        void noPlaybook_readsNoPlaybook() {
            // Act
            ticketDrillValidator.ensurePlaybookUsable(organizationId, procedureTest());
            ticketDrillValidator.ensurePlaybookUsable(organizationId, null);

            // Assert
            verifyNoInteractions(playbookQueryService);
        }
    }

    @Nested
    @DisplayName("Checking the runbook an update changes")
    class EnsureChangedRunbookUsable {

        @Test
        @DisplayName("The stored runbook sent back is not checked, also when it is no longer live")
        void sameRunbook_readsNoRunbook() {
            // Arrange: the update sends the runbook the drill already follows.
            TicketDrillRequest drill = procedureTest();
            TicketDrill stored = TicketDrill.builder().type(TicketDrillType.PROCEDURE_TEST)
                    .runbookId(drill.runbookId()).build();

            // Act
            ticketDrillValidator.ensureChangedRunbookUsable(organizationId, drill, stored);

            // Assert
            verifyNoInteractions(runbookQueryService);
        }

        @Test
        @DisplayName("Another runbook than the stored one is checked and refused when it is not live")
        void otherRunbookNotLive_throwsRunbookNotFound() {
            // Arrange: the drill follows one runbook and the update names another that is not live.
            TicketDrillRequest drill = procedureTest();
            TicketDrill stored = TicketDrill.builder().type(TicketDrillType.PROCEDURE_TEST)
                    .runbookId(UUID.randomUUID()).build();
            when(runbookQueryService.getKeysByIds(organizationId, List.of(drill.runbookId()))).thenReturn(Map.of());

            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureChangedRunbookUsable(organizationId, drill, stored))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_RUNBOOK_NOT_FOUND.getCode()));
        }

        @Test
        @DisplayName("A ticket that stores no drill yet has its runbook checked")
        void noStoredDrill_checksTheRunbook() {
            // Arrange: no stored drill, and the runbook is live.
            TicketDrillRequest drill = procedureTest();
            when(runbookQueryService.getKeysByIds(organizationId, List.of(drill.runbookId())))
                    .thenReturn(Map.of(drill.runbookId(), "KRBK-01"));

            // Act and Assert
            assertThatCode(() -> ticketDrillValidator.ensureChangedRunbookUsable(organizationId, drill, null))
                    .doesNotThrowAnyException();
            verify(runbookQueryService).getKeysByIds(organizationId, List.of(drill.runbookId()));
        }

        @Test
        @DisplayName("An update without drill details reads no runbook")
        void noDrill_readsNoRunbook() {
            // Act
            ticketDrillValidator.ensureChangedRunbookUsable(organizationId, null,
                    TicketDrill.builder().type(TicketDrillType.PROCEDURE_TEST).runbookId(UUID.randomUUID()).build());

            // Assert
            verifyNoInteractions(runbookQueryService);
        }
    }

    @Nested
    @DisplayName("Checking the playbook an update changes")
    class EnsureChangedPlaybookUsable {

        @Test
        @DisplayName("The stored playbook sent back is not checked, also when it is no longer live")
        void samePlaybook_readsNoPlaybook() {
            // Arrange: the update sends the playbook the drill already works.
            UUID playbookId = UUID.randomUUID();
            TicketDrill stored = TicketDrill.builder().type(TicketDrillType.RESPONSE_EXERCISE)
                    .playbookId(playbookId).build();

            // Act
            ticketDrillValidator.ensureChangedPlaybookUsable(organizationId, responseExercise(playbookId), stored);

            // Assert
            verifyNoInteractions(playbookQueryService);
        }

        @Test
        @DisplayName("Another playbook than the stored one is checked and refused when it is not live")
        void otherPlaybookNotLive_throwsPlaybookNotFound() {
            // Arrange: the drill works one playbook and the update names another that is not live.
            UUID playbookId = UUID.randomUUID();
            TicketDrill stored = TicketDrill.builder().type(TicketDrillType.RESPONSE_EXERCISE)
                    .playbookId(UUID.randomUUID()).build();
            when(playbookQueryService.getKeysByIds(organizationId, List.of(playbookId))).thenReturn(Map.of());

            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureChangedPlaybookUsable(organizationId,
                    responseExercise(playbookId), stored))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_PLAYBOOK_NOT_FOUND.getCode()));
        }

        @Test
        @DisplayName("A ticket that stores no drill yet has its playbook checked")
        void noStoredDrill_checksThePlaybook() {
            // Arrange: no stored drill, and the playbook is live.
            UUID playbookId = UUID.randomUUID();
            when(playbookQueryService.getKeysByIds(organizationId, List.of(playbookId)))
                    .thenReturn(Map.of(playbookId, "KPBK-01"));

            // Act and Assert
            assertThatCode(() -> ticketDrillValidator.ensureChangedPlaybookUsable(organizationId,
                    responseExercise(playbookId), null)).doesNotThrowAnyException();
            verify(playbookQueryService).getKeysByIds(organizationId, List.of(playbookId));
        }

        @Test
        @DisplayName("An update without drill details reads no playbook")
        void noDrill_readsNoPlaybook() {
            // Act
            ticketDrillValidator.ensureChangedPlaybookUsable(organizationId, null,
                    TicketDrill.builder().type(TicketDrillType.RESPONSE_EXERCISE).playbookId(UUID.randomUUID())
                            .build());

            // Assert
            verifyNoInteractions(playbookQueryService);
        }
    }

    /** A ticket of the given type and status whose drill, if it is one, ended with the given outcome. */
    private static Ticket ticketEndedWith(TicketType type, TicketStatus status, TicketDrillOutcome outcome) {
        Ticket ticket = Ticket.builder().key("OPS-12").type(type).status(status).build();
        if (type == TicketType.DRILL) {
            ticket.setDrill(TicketDrill.builder().type(TicketDrillType.PROCEDURE_TEST).outcome(outcome).build());
        }
        return ticket;
    }

    @Nested
    @DisplayName("Checking that a drill may be set to DONE")
    class EnsureDrillCanBeClosed {

        @ParameterizedTest
        @NullSource
        @EnumSource(value = TicketStatus.class, mode = EnumSource.Mode.EXCLUDE, names = "DONE")
        @DisplayName("A drill that is created as DONE or moves to it without an outcome is refused, naming the outcome")
        void drillWithoutOutcome_throwsCloseRequiresOutcome(TicketStatus previousStatus) {
            // Arrange
            Ticket drill = ticketEndedWith(TicketType.DRILL, TicketStatus.DONE, null);

            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillCanBeClosed(drill, previousStatus))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_DRILL_CLOSE_REQUIRES_OUTCOME.getCode());
                        assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_TICKET_KEY, "OPS-12")
                                .containsEntry(TicketConstant.FIELD_MISSING_FIELDS,
                                        List.of(TicketConstant.FIELD_OUTCOME));
                    });
        }

        @ParameterizedTest
        @EnumSource(TicketDrillOutcome.class)
        @DisplayName("A drill with any outcome closes, a failed one included")
        void drillWithOutcome_passes(TicketDrillOutcome outcome) {
            // Arrange
            Ticket drill = ticketEndedWith(TicketType.DRILL, TicketStatus.DONE, outcome);

            // Act and Assert
            assertThatCode(() -> ticketDrillValidator.ensureDrillCanBeClosed(drill, TicketStatus.IN_REVIEW))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A drill that was DONE already stays editable without an outcome")
        void drillAlreadyDone_passes() {
            // Arrange
            Ticket drill = ticketEndedWith(TicketType.DRILL, TicketStatus.DONE, null);

            // Act and Assert
            assertThatCode(() -> ticketDrillValidator.ensureDrillCanBeClosed(drill, TicketStatus.DONE))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A drill that moves to another status, and a ticket that is no drill, need no outcome")
        void otherMoveOrOtherTicket_passes() {
            // Arrange
            Ticket drillInReview = ticketEndedWith(TicketType.DRILL, TicketStatus.IN_REVIEW, null);
            Ticket finishedBug = ticketEndedWith(TicketType.BUG, TicketStatus.DONE, null);

            // Act and Assert
            assertThatCode(() -> ticketDrillValidator.ensureDrillCanBeClosed(drillInReview, TicketStatus.TODO))
                    .doesNotThrowAnyException();
            assertThatCode(() -> ticketDrillValidator.ensureDrillCanBeClosed(finishedBug, TicketStatus.TODO))
                    .doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Telling whether a drill says how it ended")
    class IsDrillOutcomeRecorded {

        @Test
        @DisplayName("A drill with an outcome is recorded; one without is not, and neither throws")
        void outcomeDecides() {
            // Arrange
            Ticket judged = ticketEndedWith(TicketType.DRILL, TicketStatus.IN_REVIEW, TicketDrillOutcome.FAILED);
            Ticket notJudged = ticketEndedWith(TicketType.DRILL, TicketStatus.IN_REVIEW, null);

            // Act
            boolean judgedIsRecorded = ticketDrillValidator.isDrillOutcomeRecorded(judged);
            boolean notJudgedIsRecorded = ticketDrillValidator.isDrillOutcomeRecorded(notJudged);

            // Assert
            assertThat(judgedIsRecorded).isTrue();
            assertThat(notJudgedIsRecorded).isFalse();
        }
    }
}
