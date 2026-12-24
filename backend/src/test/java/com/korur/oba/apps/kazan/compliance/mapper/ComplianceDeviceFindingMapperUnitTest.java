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
import java.util.ArrayList;
import java.util.List;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.entity.embedded.TicketIncident;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins the ticket of a failed device rule: its key names the Mac and the rule within the key column, its title and
 * description name the Mac and say what the rule asks, and the vulnerability rule lists the CVEs up to a cap. Pins
 * too how an open ticket reads back as a finding.
 *
 * Bigger picture:
 * Whoever works the ticket may not know the device rules, so the ticket itself must say what to fix.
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
            IncidentReport report = mapper.toIncidentReport("C02XK1ABJG5H", ComplianceDeviceRuleKey.FILEVAULT,
                    List.of());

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
            IncidentReport first = mapper.toIncidentReport(serialNumber, ComplianceDeviceRuleKey.BASELINE_PROFILES,
                    List.of());
            IncidentReport again = mapper.toIncidentReport(serialNumber, ComplianceDeviceRuleKey.BASELINE_PROFILES,
                    List.of());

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
            IncidentReport report = mapper.toIncidentReport("C02TEST0001", ruleKey, List.of());

            // Assert: the description opens with a sentence, not with the serial or the rule label.
            assertThat(report.description()).doesNotStartWith("Serial number").contains("must");
        }

        @Test
        @DisplayName("A Mac behind on macOS gets a ticket that lists every fixed CVE it still carries")
        void missedCves_areListedWithTheirCount() {
            // Arrange: a Mac that misses two fixed CVEs.
            List<String> missingCveIds = List.of("CVE-2026-1001", "CVE-2026-1002");

            // Act
            IncidentReport report = mapper.toIncidentReport("C02XK1ABJG5H",
                    ComplianceDeviceRuleKey.MACOS_VULNERABILITIES, missingCveIds);

            // Assert: one ticket per Mac for the rule, its CVEs listed under their total.
            assertThat(report.key()).isEqualTo("ulak-device:C02XK1ABJG5H:MACOS_VULNERABILITIES");
            assertThat(report.description()).startsWith("macOS must be updated past every security release")
                    .contains("Known CVEs this Mac still carries (2): CVE-2026-1001, CVE-2026-1002")
                    .doesNotContain(" more");
        }

        @Test
        @DisplayName("A Mac running a vulnerable app gets its own ticket that lists the CVEs its apps carry")
        void appCves_areListedOnTheAppTicket() {
            // Arrange: a Mac whose Chrome carries one CVE.
            List<String> openCveIds = List.of("CVE-2026-2001");

            // Act
            IncidentReport report = mapper.toIncidentReport("C02XK1ABJG5H",
                    ComplianceDeviceRuleKey.APP_VULNERABILITIES, openCveIds);

            // Assert: a ticket apart from the macOS one, with the app requirement and the CVE.
            assertThat(report.key()).isEqualTo("ulak-device:C02XK1ABJG5H:APP_VULNERABILITIES");
            assertThat(report.title()).isEqualTo("Mac C02XK1ABJG5H fails the device rule APP_VULNERABILITIES");
            assertThat(report.description()).startsWith("Every app the CVE feed covers")
                    .contains("Known CVEs this Mac still carries (1): CVE-2026-2001");
        }

        @Test
        @DisplayName("A Mac missing more CVEs than the cap lists the first ones and counts the rest")
        void manyMissedCves_areCappedWithACountOfTheRest() {
            // Arrange: thirty missed CVEs, five more than the ticket lists.
            List<String> missingCveIds = new ArrayList<>();
            for (int number = 1000; number < 1030; number++) {
                missingCveIds.add("CVE-2026-" + number);
            }

            // Act
            IncidentReport report = mapper.toIncidentReport("C02XK1ABJG5H",
                    ComplianceDeviceRuleKey.MACOS_VULNERABILITIES, missingCveIds);

            // Assert: the total, the first twenty-five and the count of the other five.
            assertThat(report.description()).contains("Known CVEs this Mac still carries (30): CVE-2026-1000, ")
                    .contains("CVE-2026-1024 and 5 more").doesNotContain("CVE-2026-1025");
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
