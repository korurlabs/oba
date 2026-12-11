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
import com.korur.oba.apps.kazan.playbook.service.PlaybookQueryService;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.constant.TicketExceptionLogConstant;
import com.korur.oba.apps.kazan.ticket.enums.TicketType;
import com.korur.oba.apps.kazan.vulnerability.dto.response.VulnerabilitySummaryResponse;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilitySeverity;
import com.korur.oba.apps.kazan.vulnerability.enums.VulnerabilityStatus;
import com.korur.oba.apps.kazan.vulnerability.service.VulnerabilityQueryService;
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

    // Answers the live vulnerabilities of the organization.
    @Mock
    private VulnerabilityQueryService vulnerabilityQueryService;

    // Answers the live playbooks of the organization.
    @Mock
    private PlaybookQueryService playbookQueryService;

    // Receives the line of each refusal.
    @Mock
    private LoggingService loggingService;

    // The validator under test.
    private TicketLinkValidator validator;

    @BeforeEach
    void setUp() {
        validator = new TicketLinkValidator(controlQueryService, vulnerabilityQueryService, playbookQueryService,
                loggingService);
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

    @Nested
    @DisplayName("Ensuring a vulnerability is linkable")
    class EnsureVulnerabilityLinkable {

        @Test
        @DisplayName("A live vulnerability of the organization passes")
        void liveVulnerabilityOfOrganization_passes() {
            // Arrange: the vulnerability domain knows the vulnerability as live in the organization.
            UUID vulnerabilityId = UUID.randomUUID();
            VulnerabilitySummaryResponse summary = new VulnerabilitySummaryResponse(vulnerabilityId, "KVE-01",
                    "Outdated OpenSSL", VulnerabilitySeverity.HIGH, VulnerabilityStatus.OPEN);
            when(vulnerabilityQueryService.getSummariesByIds(organizationId, List.of(vulnerabilityId)))
                    .thenReturn(Map.of(vulnerabilityId, summary));

            // Act and Assert
            assertThatCode(() -> validator.ensureVulnerabilityLinkable(organizationId, vulnerabilityId))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A ticket without a vulnerability passes without asking the vulnerability domain")
        void noVulnerability_passesWithoutARead() {
            // Act and Assert
            assertThatCode(() -> validator.ensureVulnerabilityLinkable(organizationId, null))
                    .doesNotThrowAnyException();
            verifyNoInteractions(vulnerabilityQueryService);
        }

        @Test
        @DisplayName("An unknown, foreign or deleted vulnerability is refused with KAZ_VAL_104 naming its ID")
        void missingVulnerability_throwsValidationException() {
            // Arrange: the vulnerability domain, which leaves foreign and deleted ones out, finds nothing.
            UUID vulnerabilityId = UUID.randomUUID();
            when(vulnerabilityQueryService.getSummariesByIds(organizationId, List.of(vulnerabilityId)))
                    .thenReturn(Map.of());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureVulnerabilityLinkable(organizationId, vulnerabilityId))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_VULNERABILITY_NOT_FOUND.getCode());
                        assertThat(ex.getErrorCode()).isEqualTo("KAZ_VAL_104");
                        assertThat(ex.getErrorValues())
                                .containsEntry(TicketConstant.FIELD_VULNERABILITY_ID, vulnerabilityId);
                    });
        }

        @Test
        @DisplayName("The refusal is logged before it is thrown")
        void missingVulnerability_logsTheRefusal() {
            // Arrange
            UUID vulnerabilityId = UUID.randomUUID();
            when(vulnerabilityQueryService.getSummariesByIds(organizationId, List.of(vulnerabilityId)))
                    .thenReturn(Map.of());

            // Act
            assertThatThrownBy(() -> validator.ensureVulnerabilityLinkable(organizationId, vulnerabilityId))
                    .isInstanceOf(ValidationException.class);

            // Assert
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.VALIDATOR),
                    eq(TicketExceptionLogConstant.TICKET_VULNERABILITY_NOT_FOUND), eq(vulnerabilityId),
                    eq(organizationId));
        }
    }

    @Nested
    @DisplayName("Ensuring only an incident names a playbook")
    class EnsureIncidentPlaybookAllowed {

        @Test
        @DisplayName("An incident with a playbook passes")
        void incidentWithPlaybook_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureIncidentPlaybookAllowed(TicketType.INCIDENT, UUID.randomUUID()))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A ticket of another type without a playbook passes")
        void otherTypeWithoutPlaybook_passes() {
            // Act and Assert
            assertThatCode(() -> validator.ensureIncidentPlaybookAllowed(TicketType.BUG, null))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A ticket of another type with a playbook is refused with KAZ_VAL_096 naming the type")
        void otherTypeWithPlaybook_throwsPlaybookNotAllowed() {
            // Act and Assert: a drill names its playbook in its drill details, never on the ticket.
            assertThatThrownBy(() -> validator.ensureIncidentPlaybookAllowed(TicketType.DRILL, UUID.randomUUID()))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_PLAYBOOK_NOT_ALLOWED.getCode());
                        assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_TYPE, "DRILL");
                    });
        }
    }

    @Nested
    @DisplayName("Ensuring a playbook is linkable")
    class EnsurePlaybookLinkable {

        @Test
        @DisplayName("A live playbook of the organization passes")
        void livePlaybook_passes() {
            // Arrange
            UUID playbookId = UUID.randomUUID();
            when(playbookQueryService.getKeysByIds(organizationId, List.of(playbookId)))
                    .thenReturn(Map.of(playbookId, "KPBK-01"));

            // Act and Assert
            assertThatCode(() -> validator.ensurePlaybookLinkable(organizationId, playbookId))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A ticket without a playbook passes without asking the playbook domain")
        void noPlaybook_passesWithoutARead() {
            // Act and Assert
            assertThatCode(() -> validator.ensurePlaybookLinkable(organizationId, null)).doesNotThrowAnyException();
            verifyNoInteractions(playbookQueryService);
        }

        @Test
        @DisplayName("A foreign or deleted playbook is refused with KAZ_VAL_095 naming its ID")
        void unknownPlaybook_throwsPlaybookNotFound() {
            // Arrange
            UUID playbookId = UUID.randomUUID();
            when(playbookQueryService.getKeysByIds(organizationId, List.of(playbookId))).thenReturn(Map.of());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensurePlaybookLinkable(organizationId, playbookId))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_PLAYBOOK_NOT_FOUND.getCode());
                        assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_PLAYBOOK_ID, playbookId);
                    });
        }
    }
}
