package com.korur.oba.apps.kazan.compliance.mapper;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketIncident;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Pins the ticket of a failed device rule: its key names the Mac and the rule within the key column, and its title
 * and description name the Mac and say what the rule asks. Pins too how an open ticket reads back as a finding.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@DisplayName("Putting together the ticket of a failed device rule")
class ComplianceDeviceFindingMapperUnitTest {

    private final ComplianceDeviceFindingMapper mapper = new ComplianceDeviceFindingMapper(mock(LoggingService.class));

    @Nested
    @DisplayName("Building the incident report")
    class ToIncidentReport {

        @Test
        @DisplayName("The key, title and description name the Mac by its serial number and the rule it fails")
        void appleSerial_isNamedInKeyTitleAndDescription() {
            // Act: a Mac with FileVault off.
            IncidentReport report = mapper.toIncidentReport("C02XK1ABJG5H", ComplianceDeviceRuleKey.FILEVAULT);

            // Assert
            assertThat(report.key()).isEqualTo("ulak-device:C02XK1ABJG5H:FILEVAULT");
            assertThat(report.title()).isEqualTo("Mac C02XK1ABJG5H fails the device rule FILEVAULT");
            assertThat(report.description()).startsWith("FileVault must be on")
                    .contains("Serial number: C02XK1ABJG5H").contains("Device rule: FILEVAULT");
        }

        @Test
        @DisplayName("A serial too long for the key column is replaced by a hash that stays the same for the same Mac")
        void overlongSerial_isHashedWithinTheKeyColumn() {
            // Arrange: a serial of 64 characters, the longest a device row holds.
            String serialNumber = "S".repeat(64);

            // Act
            IncidentReport first = mapper.toIncidentReport(serialNumber, ComplianceDeviceRuleKey.BASELINE_PROFILES);
            IncidentReport again = mapper.toIncidentReport(serialNumber, ComplianceDeviceRuleKey.BASELINE_PROFILES);

            // Assert: the key fits 64 characters, keeps the rule and is stable across runs.
            assertThat(first.key()).hasSize(64).startsWith("ulak-device:").endsWith(":BASELINE_PROFILES")
                    .doesNotContain(serialNumber);
            assertThat(again.key()).isEqualTo(first.key());
        }

        @ParameterizedTest(name = "{0}")
        @EnumSource(ComplianceDeviceRuleKey.class)
        @DisplayName("Every rule has a requirement sentence that opens the description")
        void everyRule_hasItsOwnRequirement(ComplianceDeviceRuleKey ruleKey) {
            // Act
            IncidentReport report = mapper.toIncidentReport("C02TEST0001", ruleKey);

            // Assert: the description opens with a sentence, not with the serial or the rule label.
            assertThat(report.description()).doesNotStartWith("Serial number").contains("must");
        }
    }

    @Nested
    @DisplayName("Reading an open ticket back as a finding")
    class ToFindingInternal {

        @Test
        @DisplayName("The finding carries the ticket key, title, priority and opening time, and the rule of its key")
        void openTicket_readsBackAsTheFindingOfItsRule() {
            // Arrange: the open ticket of a Mac failing Gatekeeper.
            Instant openedAt = Instant.parse("2026-12-22T09:00:00Z");
            Ticket ticket = Ticket.builder()
                    .key("OPS-42")
                    .title("Mac C02XK1ABJG5H fails the device rule GATEKEEPER")
                    .priority(TicketPriority.P1)
                    .createdAt(openedAt)
                    .incident(TicketIncident.builder().incidentKey("ulak-device:C02XK1ABJG5H:GATEKEEPER").build())
                    .build();

            // Act
            ComplianceDeviceFindingInternal finding = mapper.toFindingInternal(ticket);

            // Assert: every field comes from the ticket; the rule from the end of its incident key.
            assertThat(finding.ticketKey()).isEqualTo("OPS-42");
            assertThat(finding.title()).isEqualTo("Mac C02XK1ABJG5H fails the device rule GATEKEEPER");
            assertThat(finding.ruleKey()).isEqualTo(ComplianceDeviceRuleKey.GATEKEEPER);
            assertThat(finding.priority()).isEqualTo(TicketPriority.P1);
            assertThat(finding.openedAt()).isEqualTo(openedAt);
        }
    }
}
