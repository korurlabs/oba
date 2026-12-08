package com.korur.oba.apps.kazan.ticket.validator;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.entity.ComplianceControl;
import com.korur.oba.apps.kazan.compliance.entity.ComplianceRisk;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.playbook.entity.Playbook;
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.dto.request.TicketDrillRequest;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketDrill;
import com.korur.oba.apps.kazan.ticket.enums.TicketDrillType;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.dojo.exception.enums.ExceptionValidationError;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.service.LoggingService;

@ExtendWith(MockitoExtension.class)
class TicketDrillValidatorUnitTest {

    @Mock
    private PlaybookQueryService playbookQueryService;

    @Mock
    private ComplianceRiskQueryService complianceRiskQueryService;

    @Mock
    private ComplianceControlQueryService complianceControlQueryService;

    @Mock
    private LoggingService loggingService;

    private TicketDrillValidator ticketDrillValidator;

    private final UUID organizationId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        ticketDrillValidator = new TicketDrillValidator(playbookQueryService, complianceRiskQueryService,
                complianceControlQueryService, loggingService);
    }

    private static TicketDrillRequest drill() {
        return new TicketDrillRequest(TicketDrillType.BACKUP_RESTORE, UUID.randomUUID(), 6);
    }

    private static ComplianceRisk risk(UUID id) {
        ComplianceRisk risk = ComplianceRisk.builder().key("KRSK-01").title("Data loss").build();
        risk.setId(id);
        return risk;
    }

    private static ComplianceControl control(UUID id) {
        ComplianceControl control = ComplianceControl.builder().key("KCTL-01").name("Backups").build();
        control.setId(id);
        return control;
    }

    @Nested
    @DisplayName("Checking that the drill data fits the ticket type")
    class EnsureDrillDetailsMatchType {

        @ParameterizedTest
        @EnumSource(value = TicketType.class, mode = EnumSource.Mode.EXCLUDE, names = "DRILL")
        @DisplayName("A ticket of another type with drill details is refused")
        void otherTypeWithDrillDetails_throwsDrillNotAllowed(TicketType type) {
            // Arrange: drill details on a ticket that is no DRILL ticket.
            TicketDrillRequest drill = drill();

            // Act and Assert: the write is refused naming the type.
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillDetailsMatchType(type, drill, null, null, null))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_NOT_ALLOWED.getCode());
                        assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_TYPE, type.name());
                    });
        }

        @Test
        @DisplayName("A ticket of another type with a risk is refused")
        void otherTypeWithRisks_throwsDrillNotAllowed() {
            // Arrange: one risk on a bug.
            List<UUID> riskIds = List.of(UUID.randomUUID());

            // Act and Assert: the write is refused.
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillDetailsMatchType(TicketType.BUG, null, riskIds,
                    null, null))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_NOT_ALLOWED.getCode()));
        }

        @Test
        @DisplayName("A ticket of another type with a control is refused")
        void otherTypeWithControls_throwsDrillNotAllowed() {
            // Arrange: one control on a feature.
            List<UUID> controlIds = List.of(UUID.randomUUID());

            // Act and Assert: the write is refused.
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillDetailsMatchType(TicketType.FEATURE, null,
                    null, controlIds, null))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_NOT_ALLOWED.getCode()));
        }

        @Test
        @DisplayName("A ticket of another type with empty risk and control lists passes, as a full edit form sends")
        void otherTypeWithEmptyLists_passes() {
            // Act and Assert: empty lists send nothing of a drill.
            assertThatCode(() -> ticketDrillValidator.ensureDrillDetailsMatchType(TicketType.FEATURE, null,
                    List.of(), List.of(), null)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A DRILL ticket without drill details is refused")
        void drillWithoutDetails_throwsDrillRequired() {
            // Act and Assert: a new DRILL ticket must name its drill type and playbook.
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillDetailsMatchType(TicketType.DRILL, null, null,
                    null, null))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_REQUIRED.getCode());
                        assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_DRILL, "DRILL");
                    });
        }

        @Test
        @DisplayName("A DRILL ticket whose drill details lack the playbook is refused")
        void drillWithoutPlaybook_throwsDrillRequired() {
            // Arrange: drill details without a playbook.
            TicketDrillRequest drill = new TicketDrillRequest(TicketDrillType.CHAOS_ENGINEERING, null, null);

            // Act and Assert: the drill cannot follow no playbook.
            assertThatThrownBy(() -> ticketDrillValidator.ensureDrillDetailsMatchType(TicketType.DRILL, drill, null,
                    null, null))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> assertThat(ex.getErrorCode())
                            .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_REQUIRED.getCode()));
        }

        @Test
        @DisplayName("An update of a DRILL ticket that leaves the drill details out keeps the stored ones")
        void drillUpdateWithoutDetails_storedDetails_passes() {
            // Arrange: the ticket already holds its drill details.
            TicketDrill stored = TicketDrill.builder().type(TicketDrillType.DISASTER_RECOVERY)
                    .playbookId(UUID.randomUUID()).build();

            // Act and Assert: nothing is missing.
            assertThatCode(() -> ticketDrillValidator.ensureDrillDetailsMatchType(TicketType.DRILL, null, null, null,
                    stored)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A DRILL ticket with its drill type and playbook passes")
        void drillWithDetails_passes() {
            // Act and Assert: the drill details are complete.
            assertThatCode(() -> ticketDrillValidator.ensureDrillDetailsMatchType(TicketType.DRILL, drill(),
                    List.of(UUID.randomUUID()), List.of(UUID.randomUUID()), null)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("Checking the drill's playbook")
    class EnsurePlaybookUsable {

        @Test
        @DisplayName("A playbook that is no live playbook of the organization is refused")
        void playbookNotLive_throwsPlaybookNotFound() {
            // Arrange: the playbook is not among the organization's live playbooks.
            TicketDrillRequest drill = drill();
            when(playbookQueryService.getKeysByIds(organizationId, List.of(drill.playbookId()))).thenReturn(Map.of());

            // Act and Assert: the write is refused naming the playbook.
            assertThatThrownBy(() -> ticketDrillValidator.ensurePlaybookUsable(organizationId, drill))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_PLAYBOOK_NOT_FOUND.getCode());
                        assertThat(ex.getErrorValues())
                                .containsEntry(TicketConstant.FIELD_PLAYBOOK_ID, drill.playbookId());
                    });
        }

        @Test
        @DisplayName("A live playbook of the organization is returned")
        void livePlaybook_returnsIt() {
            // Arrange: the playbook is live in the organization.
            TicketDrillRequest drill = drill();
            Playbook playbook = Playbook.builder().key("KPBK-01").title("Restore").build();
            when(playbookQueryService.getKeysByIds(organizationId, List.of(drill.playbookId())))
                    .thenReturn(Map.of(drill.playbookId(), "KPBK-01"));
            when(playbookQueryService.getEntityById(organizationId, drill.playbookId())).thenReturn(playbook);

            // Act
            Playbook result = ticketDrillValidator.ensurePlaybookUsable(organizationId, drill);

            // Assert
            assertThat(result).isSameAs(playbook);
        }

        @Test
        @DisplayName("A write without drill details names no playbook and reads none")
        void noDrill_returnsNull() {
            // Act
            Playbook result = ticketDrillValidator.ensurePlaybookUsable(organizationId, null);

            // Assert
            assertThat(result).isNull();
            verifyNoInteractions(playbookQueryService);
        }
    }

    @Nested
    @DisplayName("Checking the drill's risks")
    class EnsureRisksExist {

        @Test
        @DisplayName("A risk that is no live risk of the organization is refused, naming only that risk")
        void unknownRisk_throwsRiskNotFoundNamingIt() {
            // Arrange: two risks asked, one found.
            UUID known = UUID.randomUUID();
            UUID unknown = UUID.randomUUID();
            when(complianceRiskQueryService.getEntitiesByIds(any(UUID.class), anyCollection()))
                    .thenReturn(List.of(risk(known)));

            // Act and Assert: the refusal names the missing risk alone.
            assertThatThrownBy(() -> ticketDrillValidator.ensureRisksExist(organizationId, List.of(known, unknown)))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_RISK_NOT_FOUND.getCode());
                        assertThat(ex.getErrorValues())
                                .containsEntry(TicketConstant.FIELD_RISK_IDS, List.of(unknown));
                    });
        }

        @Test
        @DisplayName("Risks of the organization are returned, a repeated ID counted once")
        void knownRisks_returnsThem() {
            // Arrange: the same risk sent twice.
            UUID id = UUID.randomUUID();
            ComplianceRisk risk = risk(id);
            when(complianceRiskQueryService.getEntitiesByIds(any(UUID.class), anyCollection()))
                    .thenReturn(List.of(risk));

            // Act
            List<ComplianceRisk> result = ticketDrillValidator.ensureRisksExist(organizationId, List.of(id, id));

            // Assert
            assertThat(result).containsExactly(risk);
        }

        @Test
        @DisplayName("No risks need no lookup")
        void noRisks_returnsEmptyWithoutLookup() {
            // Act
            List<ComplianceRisk> result = ticketDrillValidator.ensureRisksExist(organizationId, null);

            // Assert
            assertThat(result).isEmpty();
            verifyNoInteractions(complianceRiskQueryService);
        }
    }

    @Nested
    @DisplayName("Checking the drill's controls")
    class EnsureControlsExist {

        @Test
        @DisplayName("A control that is no control of the organization is refused, naming it")
        void unknownControl_throwsControlNotFoundNamingIt() {
            // Arrange: the control is not found in the organization.
            UUID unknown = UUID.randomUUID();
            when(complianceControlQueryService.getEntitiesByIds(any(UUID.class), anyCollection()))
                    .thenReturn(List.of());

            // Act and Assert: the refusal names the missing control.
            assertThatThrownBy(() -> ticketDrillValidator.ensureControlsExist(organizationId, List.of(unknown)))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_DRILL_CONTROL_NOT_FOUND.getCode());
                        assertThat(ex.getErrorValues())
                                .containsEntry(TicketConstant.FIELD_CONTROL_IDS, List.of(unknown));
                    });
        }

        @Test
        @DisplayName("Controls of the organization are returned")
        void knownControls_returnsThem() {
            // Arrange: the control is found in the organization.
            UUID id = UUID.randomUUID();
            ComplianceControl control = control(id);
            when(complianceControlQueryService.getEntitiesByIds(any(UUID.class), anyCollection()))
                    .thenReturn(List.of(control));

            // Act
            List<ComplianceControl> result = ticketDrillValidator.ensureControlsExist(organizationId, List.of(id));

            // Assert
            assertThat(result).containsExactly(control);
        }
    }

    @Nested
    @DisplayName("Checking the description with the playbook section")
    class EnsureDescriptionFits {

        @Test
        @DisplayName("A description over the limit is refused with the description's validation error")
        void overLimit_throwsValidation() {
            // Arrange: one character over the limit.
            String description = "x".repeat(TicketConstant.DESCRIPTION_MAX_LENGTH + 1);

            // Act and Assert
            assertThatThrownBy(() -> ticketDrillValidator.ensureDescriptionFits(description))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode()).isEqualTo(ExceptionValidationError.VALIDATION.getCode());
                        assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_DESCRIPTION,
                                TicketConstant.DESCRIPTION_MAX_LENGTH);
                    });
        }

        @Test
        @DisplayName("A description at the limit passes")
        void atLimit_passes() {
            // Arrange
            String description = "x".repeat(TicketConstant.DESCRIPTION_MAX_LENGTH);

            // Act and Assert
            assertThatCode(() -> ticketDrillValidator.ensureDescriptionFits(description)).doesNotThrowAnyException();
        }
    }
}
