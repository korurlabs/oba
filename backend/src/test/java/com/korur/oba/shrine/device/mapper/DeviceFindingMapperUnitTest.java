package com.korur.oba.shrine.device.mapper;

// 2. Third-party
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceFindingsEntry;
import com.korur.oba.shrine.device.dto.response.DeviceComplianceResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceFindingEmbeddedResponse;
import com.korur.oba.shrine.device.entity.Device;

/**
 * Pins the compliance of a Mac: its id, the count of its open findings and each finding with its ticket key.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@DisplayName("Mapping the compliance of a Mac")
class DeviceFindingMapperUnitTest {

    private final DeviceFindingMapper mapper = new DeviceFindingMapper(mock(LoggingService.class));

    @Nested
    @DisplayName("Mapping a Mac with its open findings")
    class ToComplianceResponse {

        @Test
        @DisplayName("Every field of every finding is carried, in order, with the count of findings")
        void macWithFindings_carriesEveryFieldAndTheCount() {
            // Arrange: a Mac with two open findings.
            Device device = Device.builder().id(UUID.randomUUID()).serialNumber("C02A").build();
            Instant openedAt = Instant.parse("2026-12-22T09:00:00Z");
            ComplianceDeviceFindingInternal fileVault = ComplianceDeviceFindingInternal.builder()
                    .ticketKey("OPS-4").title("Mac C02A fails the device rule FILEVAULT")
                    .ruleKey(ComplianceDeviceRuleKey.FILEVAULT).priority(TicketPriority.P1).openedAt(openedAt).build();
            ComplianceDeviceFindingInternal firewall = ComplianceDeviceFindingInternal.builder()
                    .ticketKey("OPS-9").title("Mac C02A fails the device rule FIREWALL")
                    .ruleKey(ComplianceDeviceRuleKey.FIREWALL).priority(TicketPriority.P1).openedAt(openedAt).build();

            // Act
            DeviceComplianceResponse compliance = mapper.toComplianceResponse(
                    new DeviceFindingsEntry(device, List.of(fileVault, firewall)));

            // Assert: the Mac, the count and the first finding in full; the second keeps its place.
            assertThat(compliance.deviceId()).isEqualTo(device.getId());
            assertThat(compliance.openFindingCount()).isEqualTo(2);
            DeviceFindingEmbeddedResponse first = compliance.openFindings().get(0);
            assertThat(first.ticketKey()).isEqualTo("OPS-4");
            assertThat(first.title()).isEqualTo("Mac C02A fails the device rule FILEVAULT");
            assertThat(first.ruleKey()).isEqualTo(ComplianceDeviceRuleKey.FILEVAULT);
            assertThat(first.priority()).isEqualTo(TicketPriority.P1);
            assertThat(first.openedAt()).isEqualTo(openedAt);
            assertThat(compliance.openFindings().get(1).ticketKey()).isEqualTo("OPS-9");
        }

        @Test
        @DisplayName("A Mac without open findings counts zero and has an empty list")
        void macWithoutFindings_countsZero() {
            // Arrange
            Device device = Device.builder().id(UUID.randomUUID()).serialNumber("C02B").build();

            // Act
            DeviceComplianceResponse compliance = mapper.toComplianceResponse(new DeviceFindingsEntry(device, List.of()));

            // Assert
            assertThat(compliance.openFindingCount()).isZero();
            assertThat(compliance.openFindings()).isEmpty();
        }
    }
}
