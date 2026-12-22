package com.korur.oba.shrine.device.service.impl;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.entity.DeviceDeclarationStatus;
import com.korur.oba.shrine.device.enums.DeviceDeclarationValidity;
import com.korur.oba.shrine.device.repository.DeviceDeclarationRepository;
import com.korur.oba.shrine.device.repository.DeviceDeclarationStatusRepository;
import com.korur.oba.shrine.device.service.DeviceInventoryService;

/**
 * Purpose:
 * Unit tests of storing the declaration statuses a Mac reports: one row per device and declaration, a
 * reported list replacing the earlier one, and every status of a declaration Ulak never sent left out.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Storing declaration status reports")
class DeviceDeclarationStatusServiceImplUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-22T10:00:00Z");

    private final UUID organizationId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();

    @Mock
    private DeviceDeclarationRepository deviceDeclarationRepository;
    @Mock
    private DeviceDeclarationStatusRepository deviceDeclarationStatusRepository;
    @Mock
    private DeviceInventoryService deviceInventoryService;
    @Mock
    private LoggingService loggingService;
    @Captor
    private ArgumentCaptor<List<DeviceDeclarationStatus>> savedStatuses;
    @Captor
    private ArgumentCaptor<Map<String, Object>> recordedUpdateState;

    private DeviceDeclarationStatusServiceImpl service;
    private DeviceDeclaration activation;
    private DeviceDeclaration update;

    @BeforeEach
    void setUp() {
        service = new DeviceDeclarationStatusServiceImpl(deviceDeclarationRepository,
                deviceDeclarationStatusRepository, deviceInventoryService, new ObjectMapper(), loggingService,
                Clock.fixed(NOW, ZoneOffset.UTC));
        activation = declaration("com.korur.ulak.activation", "com.apple.activation.simple");
        update = declaration("com.korur.ulak.update", "com.apple.configuration.softwareupdate.enforcement.specific");
    }

    private DeviceDeclaration declaration(String identifier, String type) {
        DeviceDeclaration declaration = DeviceDeclaration.builder()
                .organizationId(organizationId)
                .identifier(identifier)
                .type(type)
                .payload(Map.of())
                .serverToken("token-" + identifier)
                .build();
        declaration.setId(UUID.randomUUID());
        return declaration;
    }

    private void organizationHasDeclarations() {
        when(deviceDeclarationRepository.findByOrganizationIdOrderByIdentifierAsc(organizationId))
                .thenReturn(List.of(activation, update));
    }

    private static String report(String declarations) {
        return "{\"StatusItems\":{\"management\":{\"declarations\":" + declarations + "}},\"FullReport\":true}";
    }

    @Nested
    @DisplayName("saveStatusReport")
    class SaveStatusReport {

        @Test
        @DisplayName("Each reported declaration is stored for the device with its token, state and reasons")
        void reportedDeclarations_areStored() {
            // Arrange
            organizationHasDeclarations();
            String statusReport = report("{\"activations\":[{\"identifier\":\"com.korur.ulak.activation\","
                    + "\"active\":true,\"valid\":\"valid\",\"server-token\":\"token-a\"}],"
                    + "\"configurations\":[{\"identifier\":\"com.korur.ulak.update\",\"active\":false,"
                    + "\"valid\":\"invalid\",\"server-token\":\"token-b\","
                    + "\"reasons\":[{\"code\":\"Error.ConfigurationCannotBeApplied\"}]}],"
                    + "\"assets\":[],\"management\":[]}");

            // Act
            service.saveStatusReport(organizationId, deviceId, statusReport);

            // Assert
            verify(deviceDeclarationStatusRepository).saveAll(savedStatuses.capture());
            List<DeviceDeclarationStatus> statuses = savedStatuses.getValue();
            assertThat(statuses).hasSize(2);
            DeviceDeclarationStatus activationStatus = statuses.get(0);
            assertEquals(organizationId, activationStatus.getOrganizationId());
            assertEquals(deviceId, activationStatus.getDeviceId());
            assertEquals(activation.getId(), activationStatus.getDeclarationId());
            assertEquals("token-a", activationStatus.getServerToken());
            assertEquals(true, activationStatus.isActive());
            assertEquals(DeviceDeclarationValidity.VALID, activationStatus.getValidity());
            assertEquals(null, activationStatus.getReasons());
            assertEquals(NOW, activationStatus.getReportedAt());
            DeviceDeclarationStatus updateStatus = statuses.get(1);
            assertEquals(update.getId(), updateStatus.getDeclarationId());
            assertEquals(false, updateStatus.isActive());
            assertEquals(DeviceDeclarationValidity.INVALID, updateStatus.getValidity());
            assertEquals(List.of(Map.of("code", "Error.ConfigurationCannotBeApplied")), updateStatus.getReasons());
        }

        @Test
        @DisplayName("A reported list replaces the device's earlier statuses, removed before the new ones are stored")
        void reportedList_replacesEarlierStatuses() {
            // Arrange
            organizationHasDeclarations();

            // Act
            service.saveStatusReport(organizationId, deviceId, report("{\"activations\":[],\"configurations\":[],"
                    + "\"assets\":[],\"management\":[]}"));

            // Assert
            InOrder order = inOrder(deviceDeclarationStatusRepository);
            order.verify(deviceDeclarationStatusRepository).deleteByDeviceIdAndOrganizationId(deviceId,
                    organizationId);
            order.verify(deviceDeclarationStatusRepository).saveAll(savedStatuses.capture());
            assertThat(savedStatuses.getValue()).isEmpty();
        }

        @Test
        @DisplayName("A report without the declarations item leaves the stored statuses as they are")
        void reportWithoutDeclarations_changesNothing() {
            // Arrange
            organizationHasDeclarations();

            // Act
            service.saveStatusReport(organizationId, deviceId,
                    "{\"StatusItems\":{\"device\":{\"operating-system\":{\"version\":\"15.2\"}}}}");

            // Assert
            verify(deviceDeclarationStatusRepository, never()).deleteByDeviceIdAndOrganizationId(any(), any());
            verify(deviceDeclarationStatusRepository, never()).saveAll(anyList());
        }

        @Test
        @DisplayName("A declaration the organization does not have, or a missing or too long token, is left out")
        void unsentDeclarations_areLeftOut() {
            // Arrange
            organizationHasDeclarations();
            String statusReport = report("{\"configurations\":["
                    + "{\"identifier\":\"com.other.declaration\",\"server-token\":\"token-x\"},"
                    + "{\"identifier\":\"com.korur.ulak.update\"},"
                    + "{\"identifier\":\"com.korur.ulak.activation\",\"server-token\":\"" + "t".repeat(65) + "\"}]}");

            // Act
            service.saveStatusReport(organizationId, deviceId, statusReport);

            // Assert
            verify(deviceDeclarationStatusRepository).saveAll(savedStatuses.capture());
            assertThat(savedStatuses.getValue()).isEmpty();
        }

        @Test
        @DisplayName("A declaration listed twice keeps one status, the last one listed")
        void declarationListedTwice_keepsOneStatus() {
            // Arrange
            organizationHasDeclarations();
            String statusReport = report("{\"activations\":[{\"identifier\":\"com.korur.ulak.update\","
                    + "\"server-token\":\"token-old\"}],\"configurations\":[{\"identifier\":\"com.korur.ulak.update\","
                    + "\"server-token\":\"token-new\"}]}");

            // Act
            service.saveStatusReport(organizationId, deviceId, statusReport);

            // Assert
            verify(deviceDeclarationStatusRepository).saveAll(savedStatuses.capture());
            assertThat(savedStatuses.getValue()).hasSize(1);
            assertEquals("token-new", savedStatuses.getValue().get(0).getServerToken());
        }

        @Test
        @DisplayName("A validity Ulak does not know, or none, is stored as UNKNOWN and inactive")
        void unknownValidity_isStoredAsUnknown() {
            // Arrange
            organizationHasDeclarations();
            String statusReport = report("{\"configurations\":[{\"identifier\":\"com.korur.ulak.update\","
                    + "\"server-token\":\"token-b\",\"valid\":\"pending\"},"
                    + "{\"identifier\":\"com.korur.ulak.activation\","
                    + "\"server-token\":\"token-a\"}]}");

            // Act
            service.saveStatusReport(organizationId, deviceId, statusReport);

            // Assert
            verify(deviceDeclarationStatusRepository).saveAll(savedStatuses.capture());
            assertEquals(DeviceDeclarationValidity.UNKNOWN, savedStatuses.getValue().get(0).getValidity());
            assertEquals(DeviceDeclarationValidity.UNKNOWN, savedStatuses.getValue().get(1).getValidity());
            assertEquals(false, savedStatuses.getValue().get(1).isActive());
        }

        @Test
        @DisplayName("A NUL character in a reason is dropped and the rest of the report is stored")
        void nulCharacterInReason_isDropped() {
            // Arrange
            organizationHasDeclarations();
            String statusReport = report("{\"configurations\":[{\"identifier\":\"com.korur.ulak.update\","
                    + "\"server-token\":\"token-b\",\"valid\":\"invalid\","
                    + "\"reasons\":[{\"code\":\"Error\\u0000Unknown\",\"path\":\"C:\\\\u0000\"}]},"
                    + "{\"identifier\":\"com.korur.ulak.activation\",\"server-token\":\"token-a\"}]}");

            // Act
            service.saveStatusReport(organizationId, deviceId, statusReport);

            // Assert
            verify(deviceDeclarationStatusRepository).saveAll(savedStatuses.capture());
            assertThat(savedStatuses.getValue()).hasSize(2);
            assertEquals(List.of(Map.of("code", "ErrorUnknown", "path", "C:\\u0000")),
                    savedStatuses.getValue().get(0).getReasons());
        }

        @Test
        @DisplayName("A report that is not JSON is refused with DEV_API_002 and stores nothing")
        void unreadableReport_isRefused() {
            // Act
            BadRequestException refusal = assertThrows(BadRequestException.class,
                    () -> service.saveStatusReport(organizationId, deviceId, "{not json"));

            // Assert
            assertEquals("DEV_API_002", refusal.getErrorCode());
            verify(deviceDeclarationStatusRepository, never()).deleteByDeviceIdAndOrganizationId(any(), any());
            verify(deviceDeclarationStatusRepository, never()).saveAll(anyList());
        }

        @Test
        @DisplayName("The update state and macOS version a Mac reports are stored as its update inventory")
        void reportedUpdateState_isRecorded() {
            // Arrange: the Mac's first full report names its install state, the pending and the running version.
            organizationHasDeclarations();
            String fullReport = "{\"StatusItems\":{\"softwareupdate\":{\"install-state\":\"downloading\","
                    + "\"pending-version\":{\"os-version\":\"15.2\",\"build-version\":\"24C101\"}},"
                    + "\"device\":{\"operating-system\":{\"version\":\"14.6\",\"build-version\":\"23G80\"}}}}";

            // Act: the report is saved.
            service.saveStatusReport(organizationId, deviceId, fullReport);

            // Assert: every value is handed to the inventory by its status path.
            verify(deviceInventoryService).recordSoftwareUpdateState(eq(organizationId), eq(deviceId),
                    recordedUpdateState.capture());
            assertEquals(Map.of("softwareupdate.install-state", "downloading",
                    "softwareupdate.pending-version.os-version", "15.2",
                    "softwareupdate.pending-version.build-version", "24C101",
                    "device.operating-system.version", "14.6",
                    "device.operating-system.build-version", "23G80"), recordedUpdateState.getValue());
        }

        @Test
        @DisplayName("A value missing under its reported item is handed on as gone, and an unreported item not at all")
        void pendingVersionGone_isRecordedAsGone() {
            // Arrange: after the install the Mac reports its update item with no pending version, and no device item.
            organizationHasDeclarations();
            String changeReport = "{\"StatusItems\":{\"softwareupdate\":{\"install-state\":\"none\","
                    + "\"pending-version\":null}}}";

            // Act: the report is saved.
            service.saveStatusReport(organizationId, deviceId, changeReport);

            // Assert: the pending version is gone and the running version is not named.
            verify(deviceInventoryService).recordSoftwareUpdateState(eq(organizationId), eq(deviceId),
                    recordedUpdateState.capture());
            Map<String, Object> expected = new HashMap<>();
            expected.put("softwareupdate.install-state", "none");
            expected.put("softwareupdate.pending-version.os-version", null);
            expected.put("softwareupdate.pending-version.build-version", null);
            assertEquals(expected, recordedUpdateState.getValue());
        }

        @Test
        @DisplayName("A reported value that is not short text is handed on as gone, never stored")
        void oddValue_isRecordedAsGone() {
            // Arrange: the Mac sends a number as its install state and an overlong version.
            organizationHasDeclarations();
            String oddReport = "{\"StatusItems\":{\"softwareupdate\":{\"install-state\":7},"
                    + "\"device\":{\"operating-system\":{\"version\":\"" + "9".repeat(65) + "\"}}}}";

            // Act: the report is saved.
            service.saveStatusReport(organizationId, deviceId, oddReport);

            // Assert: neither value is kept.
            verify(deviceInventoryService).recordSoftwareUpdateState(eq(organizationId), eq(deviceId),
                    recordedUpdateState.capture());
            assertEquals(null, recordedUpdateState.getValue().get("softwareupdate.install-state"));
            assertEquals(null, recordedUpdateState.getValue().get("device.operating-system.version"));
            assertTrue(recordedUpdateState.getValue().containsKey("softwareupdate.install-state"));
            assertTrue(recordedUpdateState.getValue().containsKey("device.operating-system.version"));
        }

        @Test
        @DisplayName("A report of only the pending version keeps the stored install state and macOS version")
        void onlyPendingVersion_keepsOtherItems() {
            // Arrange: the Mac reports only its changed pending version.
            organizationHasDeclarations();
            String changeReport = "{\"StatusItems\":{\"softwareupdate\":{\"pending-version\":"
                    + "{\"os-version\":\"15.3\",\"build-version\":\"24D60\"}}}}";

            // Act: the report is saved.
            service.saveStatusReport(organizationId, deviceId, changeReport);

            // Assert: only the pending version is handed on, so the other stored values stay.
            verify(deviceInventoryService).recordSoftwareUpdateState(eq(organizationId), eq(deviceId),
                    recordedUpdateState.capture());
            assertEquals(Map.of("softwareupdate.pending-version.os-version", "15.3",
                    "softwareupdate.pending-version.build-version", "24D60"), recordedUpdateState.getValue());
        }

        @Test
        @DisplayName("A report of only the install state keeps the stored pending version and macOS version")
        void onlyInstallState_keepsOtherItems() {
            // Arrange: the Mac reports only its changed install state.
            organizationHasDeclarations();
            String changeReport = "{\"StatusItems\":{\"softwareupdate\":{\"install-state\":\"installing\"}}}";

            // Act: the report is saved.
            service.saveStatusReport(organizationId, deviceId, changeReport);

            // Assert: only the install state is handed on.
            verify(deviceInventoryService).recordSoftwareUpdateState(eq(organizationId), eq(deviceId),
                    recordedUpdateState.capture());
            assertEquals(Map.of("softwareupdate.install-state", "installing"), recordedUpdateState.getValue());
        }

        @Test
        @DisplayName("A report of only the macOS version and build keeps the stored update state")
        void onlyOperatingSystem_keepsUpdateItems() {
            // Arrange: after the install the Mac reports only its running version and build.
            organizationHasDeclarations();
            String changeReport = "{\"StatusItems\":{\"device\":{\"operating-system\":"
                    + "{\"version\":\"15.3\",\"build-version\":\"24D60\"}}}}";

            // Act: the report is saved.
            service.saveStatusReport(organizationId, deviceId, changeReport);

            // Assert: only the running version and build are handed on.
            verify(deviceInventoryService).recordSoftwareUpdateState(eq(organizationId), eq(deviceId),
                    recordedUpdateState.capture());
            assertEquals(Map.of("device.operating-system.version", "15.3",
                    "device.operating-system.build-version", "24D60"), recordedUpdateState.getValue());
        }

        @Test
        @DisplayName("A report that names no update value leaves the update inventory as it is")
        void reportWithoutUpdateState_recordsNothing() {
            // Arrange: the report carries only the declarations item.
            organizationHasDeclarations();

            // Act: the report is saved.
            service.saveStatusReport(organizationId, deviceId, report("{\"configurations\":[]}"));

            // Assert: the inventory is not touched.
            verify(deviceInventoryService, never()).recordSoftwareUpdateState(any(), any(), anyMap());
        }
    }
}
