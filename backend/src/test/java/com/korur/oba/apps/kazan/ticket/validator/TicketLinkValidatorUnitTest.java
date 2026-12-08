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
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.response.ComplianceRiskSummaryResponse;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceRiskLevel;
import com.korur.oba.apps.kazan.compliance.service.ComplianceRiskQueryService;
import com.korur.oba.apps.kazan.exception.ExceptionDomainKazanError;
import com.korur.oba.apps.kazan.ticket.constant.TicketConstant;
import com.korur.oba.apps.kazan.ticket.constant.TicketExceptionLogConstant;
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
 * Pins the check on the vulnerability and the risk a ticket links to: each must be a live record of the ticket's
 * organization, and a ticket without the link passes.
 *
 * Bigger picture:
 * The ticket stores both links as plain IDs, so this validator is the only guard against a link to another
 * organization's record or to a deleted one.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Checking the compliance records a ticket links to")
class TicketLinkValidatorUnitTest {

    // The organization of every request in these tests.
    private final UUID organizationId = UUID.randomUUID();

    // Answers the live vulnerabilities of the organization.
    @Mock
    private VulnerabilityQueryService vulnerabilityQueryService;

    // Answers the live risks of the organization.
    @Mock
    private ComplianceRiskQueryService riskQueryService;

    // Receives the line of each refusal.
    @Mock
    private LoggingService loggingService;

    // The validator under test.
    private TicketLinkValidator validator;

    @BeforeEach
    void setUp() {
        validator = new TicketLinkValidator(vulnerabilityQueryService, riskQueryService, loggingService);
    }

    @Nested
    @DisplayName("Ensuring a vulnerability is linkable")
    class EnsureVulnerabilityLinkable {

        @Test
        @DisplayName("A live vulnerability of the organization passes")
        void liveVulnerability_passes() {
            // Arrange
            UUID vulnerabilityId = UUID.randomUUID();
            VulnerabilitySummaryResponse summary = new VulnerabilitySummaryResponse(vulnerabilityId, "KVE-01", "Patch",
                    VulnerabilitySeverity.HIGH, VulnerabilityStatus.OPEN);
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
        @DisplayName("A foreign or deleted vulnerability is refused with KAZ_VAL_087 naming its ID")
        void unknownVulnerability_throwsValidationException() {
            // Arrange
            UUID vulnerabilityId = UUID.randomUUID();
            when(vulnerabilityQueryService.getSummariesByIds(organizationId, List.of(vulnerabilityId)))
                    .thenReturn(Map.of());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureVulnerabilityLinkable(organizationId, vulnerabilityId))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_VULNERABILITY_NOT_FOUND.getCode());
                        assertThat(ex.getErrorCode()).isEqualTo("KAZ_VAL_087");
                        assertThat(ex.getErrorValues())
                                .containsEntry(TicketConstant.FIELD_VULNERABILITY_ID, vulnerabilityId);
                    });
        }

        @Test
        @DisplayName("The refusal is logged before it is thrown")
        void unknownVulnerability_logsTheRefusal() {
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
    @DisplayName("Ensuring a risk is linkable")
    class EnsureRiskLinkable {

        @Test
        @DisplayName("A live risk of the organization passes")
        void liveRisk_passes() {
            // Arrange
            UUID riskId = UUID.randomUUID();
            ComplianceRiskSummaryResponse summary = new ComplianceRiskSummaryResponse(riskId, "KRSK-01", "Leak",
                    ComplianceRiskLevel.HIGH);
            when(riskQueryService.getSummariesByIds(organizationId, List.of(riskId)))
                    .thenReturn(Map.of(riskId, summary));

            // Act and Assert
            assertThatCode(() -> validator.ensureRiskLinkable(organizationId, riskId)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A ticket without a risk passes without asking the compliance domain")
        void noRisk_passesWithoutARead() {
            // Act and Assert
            assertThatCode(() -> validator.ensureRiskLinkable(organizationId, null)).doesNotThrowAnyException();
            verify(riskQueryService, never()).getSummariesByIds(any(), any());
        }

        @Test
        @DisplayName("A foreign or deleted risk is refused with KAZ_VAL_088 naming its ID")
        void unknownRisk_throwsValidationException() {
            // Arrange
            UUID riskId = UUID.randomUUID();
            when(riskQueryService.getSummariesByIds(organizationId, List.of(riskId))).thenReturn(Map.of());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureRiskLinkable(organizationId, riskId))
                    .isInstanceOfSatisfying(ValidationException.class, ex -> {
                        assertThat(ex.getErrorCode())
                                .isEqualTo(ExceptionDomainKazanError.VAL_TICKET_RISK_NOT_FOUND.getCode());
                        assertThat(ex.getErrorCode()).isEqualTo("KAZ_VAL_088");
                        assertThat(ex.getErrorValues()).containsEntry(TicketConstant.FIELD_RISK_ID, riskId);
                    });
        }

        @Test
        @DisplayName("The refusal is logged before it is thrown")
        void unknownRisk_logsTheRefusal() {
            // Arrange
            UUID riskId = UUID.randomUUID();
            when(riskQueryService.getSummariesByIds(organizationId, List.of(riskId))).thenReturn(Map.of());

            // Act
            assertThatThrownBy(() -> validator.ensureRiskLinkable(organizationId, riskId))
                    .isInstanceOf(ValidationException.class);

            // Assert
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.VALIDATOR),
                    eq(TicketExceptionLogConstant.TICKET_RISK_NOT_FOUND), eq(riskId), eq(organizationId));
        }
    }
}
