package com.korur.oba.apps.kazan.ticket.validator;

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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRequirementControlResponse;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.service.ComplianceControlQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.constant.TicketExceptionLogConstant;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the check on the control a ticket implements: it must be a control of the ticket's
 * organization, and a ticket without a control passes.
 *
 * Bigger picture:
 * The ticket stores the control as a plain ID, so this validator is the only guard against
 * a link to another organization's control or to a deleted one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-09
 * @updated 2026-12-09
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Checking the compliance records a ticket links to")
class TicketLinkValidatorUnitTest {

    // The organization of every request in these tests.
    private final UUID organizationId = UUID.randomUUID();

    // Answers the controls of the organization.
    @Mock
    private ComplianceControlQueryService controlQueryService;

    // Receives the line of each refusal.
    @Mock
    private LoggingService loggingService;

    // The validator under test.
    private TicketLinkValidator validator;

    @BeforeEach
    void setUp() {
        validator = new TicketLinkValidator(controlQueryService, loggingService);
    }

    @Nested
    @DisplayName("Ensuring a control is linkable")
    class EnsureControlLinkable {

        @Test
        @DisplayName("A control of the organization passes")
        void controlOfOrganization_passes() {
            // Arrange
            UUID controlId = UUID.randomUUID();
            ComplianceRequirementControlResponse summary = new ComplianceRequirementControlResponse(controlId,
                    "KCTL-01", "Backups", ComplianceControlOutcome.PASS);
            when(controlQueryService.getSummariesByIds(organizationId, List.of(controlId)))
                    .thenReturn(Map.of(controlId, summary));

            // Act and Assert
            assertThatCode(() -> validator.ensureControlLinkable(organizationId, controlId))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A ticket without a control passes without asking the compliance domain")
        void noControl_passesWithoutARead() {
            // Act and Assert
            assertThatCode(() -> validator.ensureControlLinkable(organizationId, null)).doesNotThrowAnyException();
            verifyNoInteractions(controlQueryService);
        }

        @Test
        @DisplayName("A foreign or unknown control is refused with KAZ_VAL_090 naming its ID")
        void unknownControl_throwsValidationException() {
            // Arrange
            UUID controlId = UUID.randomUUID();
            when(controlQueryService.getSummariesByIds(organizationId, List.of(controlId))).thenReturn(Map.of());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureControlLinkable(organizationId, controlId))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_CONTROL_NOT_FOUND.getCode());
                        assertThat(ex.getErrorCode()).isEqualTo("KAZ_VAL_090");
                        assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_CONTROL_ID, controlId);
                    });
        }

        @Test
        @DisplayName("The refusal is logged before it is thrown")
        void unknownControl_logsTheRefusal() {
            // Arrange
            UUID controlId = UUID.randomUUID();
            when(controlQueryService.getSummariesByIds(organizationId, List.of(controlId))).thenReturn(Map.of());

            // Act
            assertThatThrownBy(() -> validator.ensureControlLinkable(organizationId, controlId))
                    .isInstanceOf(ValidationException.class);

            // Assert
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.VALIDATOR),
                    eq(TicketExceptionLogConstant.TICKET_CONTROL_NOT_FOUND), eq(controlId), eq(organizationId));
        }
    }
}
