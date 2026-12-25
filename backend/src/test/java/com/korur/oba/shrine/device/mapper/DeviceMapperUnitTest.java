package com.korur.oba.shrine.device.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceFindingInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleKey;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDeviceFindingQueryService;
import com.korur.oba.apps.kazan.ticket.enums.TicketPriority;
import com.korur.oba.connect.apple.helper.AppleMdmPlistHelper;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceConstant;
import com.korur.oba.shrine.device.constant.DeviceInventoryConstant;
import com.korur.oba.shrine.device.constant.DeviceUpdateDeclarationConstant;
import com.korur.oba.shrine.device.dto.DeviceAssetEntry;
import com.korur.oba.shrine.device.dto.DeviceBaselineEntry;
import com.korur.oba.shrine.device.dto.DeviceErrorChainEntry;
import com.korur.oba.shrine.device.dto.DeviceInstalledAppEntry;
import com.korur.oba.shrine.device.dto.DevicePostureEntry;
import com.korur.oba.shrine.device.dto.DevicePostureVerdict;
import com.korur.oba.shrine.device.dto.response.DeviceCommandResponse;
import com.korur.oba.shrine.device.dto.response.DeviceComplianceResponse;
import com.korur.oba.shrine.device.dto.response.DeviceDetailResponse;
import com.korur.oba.shrine.device.dto.response.DeviceInstalledAppResponse;
import com.korur.oba.shrine.device.dto.response.DeviceListResponse;
import com.korur.oba.shrine.device.dto.response.DeviceOwnerResponse;
import com.korur.oba.shrine.device.dto.response.DevicePostureCheckResponse;
import com.korur.oba.shrine.device.dto.response.DevicePostureCheckResponse.DevicePostureScoreResponse;
import com.korur.oba.shrine.device.dto.response.embedded.DeviceFindingEmbeddedResponse;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceDeclaration;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.entity.DeviceInstalledApp;
import com.korur.oba.shrine.device.entity.DeviceInventory;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceInventoryKind;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.helper.DeviceHelper;
import com.korur.oba.shrine.device.service.DeviceBaselineQueryService;
import com.korur.oba.shrine.device.service.DeviceDeclarationQueryService;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;
import com.korur.oba.shrine.device.service.DeviceFileVaultKeyQueryService;
import com.korur.oba.shrine.device.service.DeviceInventoryQueryService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Purpose:
 * Unit tests of {@link DeviceMapper}: the list rows, the owner response, the audit values of an owner
 * change, the compliance of a Mac with its open Kazan findings and the answer to Cloudflare's posture check.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mapping a managed Mac")
class DeviceMapperUnitTest {

    // The person who owns the Mac.
    private final UUID ownerUserId = UUID.randomUUID();

    // Answers the owner.
    @Mock
    private UserQueryService userQueryService;

    // Answers the active enrollment of the Mac.
    @Mock
    private DeviceEnrollmentQueryService deviceEnrollmentQueryService;

    // Answers the stored inventory of the Mac.
    @Mock
    private DeviceInventoryQueryService deviceInventoryQueryService;

    // Answers which Macs have an escrowed recovery key that counts.
    @Mock
    private DeviceFileVaultKeyQueryService deviceFileVaultKeyQueryService;

    // Answers the organization's effective baseline.
    @Mock
    private DeviceBaselineQueryService deviceBaselineQueryService;

    // Answers the organization's update enforcement.
    @Mock
    private DeviceDeclarationQueryService deviceDeclarationQueryService;

    // Reads the stored ErrorChain of a failed command.
    @Mock
    private AppleMdmPlistHelper appleMdmPlistHelper;

    // Answers the open Kazan findings of each Mac by serial number.
    @Mock
    private ComplianceDeviceFindingQueryService complianceDeviceFindingQueryService;

    // Takes the logs.
    @Mock
    private LoggingService loggingService;

    // The mapper under test.
    private DeviceMapper mapper;

    /**
     * Purpose:
     * Builds the mapper over the mocked lookup.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-24
     */
    @BeforeEach
    void setUp() {
        mapper = new DeviceMapper(userQueryService, deviceEnrollmentQueryService, deviceInventoryQueryService,
                deviceFileVaultKeyQueryService, deviceBaselineQueryService, deviceDeclarationQueryService,
                appleMdmPlistHelper, new DeviceHelper(loggingService), complianceDeviceFindingQueryService,
                loggingService);
    }

    /**
     * Purpose:
     * An update report of a Mac that is downloading macOS 15.2.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private static DeviceInventory anUpdateReport() {
        return DeviceInventory.builder().kind(DeviceInventoryKind.SOFTWARE_UPDATE)
                .data(Map.of(DeviceUpdateDeclarationConstant.STATUS_ITEM_INSTALL_STATE, "downloading",
                        DeviceUpdateDeclarationConstant.STATUS_ITEM_PENDING_OS_VERSION, "15.2"))
                .collectedAt(Instant.parse("2026-12-24T09:01:05Z")).build();
    }

    /**
     * Purpose:
     * An update enforcement that makes every Mac install macOS 15.2 by the end of 7 January 2027.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     */
    private static DeviceDeclaration anUpdateEnforcement() {
        return DeviceDeclaration.builder().identifier(DeviceUpdateDeclarationConstant.ENFORCEMENT_IDENTIFIER)
                .payload(Map.of(DeviceUpdateDeclarationConstant.KEY_TARGET_OS_VERSION, "15.2",
                        DeviceUpdateDeclarationConstant.KEY_TARGET_LOCAL_DATE_TIME, "2027-01-07T18:00:00"))
                .build();
    }

    /**
     * Purpose:
     * A SecurityInfo answer that reports only whether FileVault is on.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     */
    private static DeviceInventory aSecurityInfo(boolean fileVaultEnabled) {
        return DeviceInventory.builder().kind(DeviceInventoryKind.SECURITY_INFO)
                .data(Map.of(DeviceInventoryConstant.FIELD_FILEVAULT_ENABLED, fileVaultEnabled))
                .collectedAt(Instant.parse("2026-12-20T09:01:05Z")).build();
    }

    /**
     * Purpose:
     * A device with an owner and a reported owner.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @return the device
     */
    private Device anOwnedDevice() {
        return Device.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID()).serialNumber("C02TEST0001")
                .ownerUserId(ownerUserId).suggestedOwnerEmail("reported@example.com").build();
    }

    /**
     * Purpose:
     * The effective baseline of an organization, with the given minimum macOS version.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     * @param minimumMacosVersion the lowest macOS version accepted
     * @return the baseline
     */
    private DeviceBaselineEntry aBaseline(String minimumMacosVersion) {
        return new DeviceBaselineEntry(true, true, 300, 12, 14, minimumMacosVersion, true);
    }


    /**
     * Purpose:
     * The rows of the device list.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-24
     */
    @Nested
    @DisplayName("toListResponses")
    class ToListResponses {

        /**
         * Purpose:
         * Every field of a row is filled from the device and its owner's user.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-24
         */
        @Test
        @DisplayName("Fills every field of a row from the device and its owner")
        void ownedDevice_fillsEveryField() {
            // Arrange
            Instant lastCheckIn = Instant.parse("2026-12-20T09:15:00Z");
            Device device = Device.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID())
                    .serialNumber("C02TEST0001").name("Ayse's MacBook").model("Mac14,2").osVersion("15.2")
                    .ownerUserId(ownerUserId).suggestedOwnerEmail("reported@example.com")
                    .status(DeviceStatus.ENROLLED).lastCheckInAt(lastCheckIn).build();
            User owner = User.builder().id(ownerUserId).email("owner@example.com")
                    .profile(UserProfile.builder().firstName("Ayse").lastName("Yilmaz").build()).build();
            when(userQueryService.getUserEntitiesByIds(List.of(ownerUserId))).thenReturn(List.of(owner));

            // Act
            List<DeviceListResponse> rows = mapper.toListResponses(List.of(device));

            // Assert
            assertThat(rows).hasSize(1);
            DeviceListResponse row = rows.getFirst();
            assertThat(row.id()).isEqualTo(device.getId());
            assertThat(row.serialNumber()).isEqualTo("C02TEST0001");
            assertThat(row.name()).isEqualTo("Ayse's MacBook");
            assertThat(row.model()).isEqualTo("Mac14,2");
            assertThat(row.osVersion()).isEqualTo("15.2");
            assertThat(row.suggestedOwnerEmail()).isEqualTo("reported@example.com");
            assertThat(row.status()).isEqualTo(DeviceStatus.ENROLLED);
            assertThat(row.lastCheckInAt()).isEqualTo(lastCheckIn);
            assertThat(row.owner().id()).isEqualTo(ownerUserId);
            assertThat(row.owner().firstName()).isEqualTo("Ayse");
            assertThat(row.owner().lastName()).isEqualTo("Yilmaz");
            assertThat(row.owner().email()).isEqualTo("owner@example.com");
            assertThat(row.fileVaultKeyMissing()).isNull();
            assertThat(row.update()).isNull();
        }

        /**
         * Purpose:
         * Each row carries its Mac's update state beside the organization's required version and day, read in
         * one lookup for the page.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-24
         * @updated 2026-12-24
         */
        @Test
        @DisplayName("Shows each Mac's update state and the required version and day, read once for the page")
        void updateStateAndEnforcement_areShownPerRow() {
            // Arrange: two Macs of one organization with an update enforcement; only the first reported.
            UUID organizationId = UUID.randomUUID();
            Device reporting = Device.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .serialNumber("C02TEST0001").build();
            Device silent = Device.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .serialNumber("C02TEST0002").build();
            List<UUID> pageIds = List.of(reporting.getId(), silent.getId());
            when(deviceInventoryQueryService.findInventories(organizationId, pageIds,
                    DeviceInventoryKind.SECURITY_INFO)).thenReturn(Map.of());
            when(deviceInventoryQueryService.findInventories(organizationId, pageIds,
                    DeviceInventoryKind.SOFTWARE_UPDATE)).thenReturn(Map.of(reporting.getId(), anUpdateReport()));
            when(deviceDeclarationQueryService.findAppliedUpdateEnforcement(organizationId))
                    .thenReturn(Optional.of(anUpdateEnforcement()));

            // Act: the page is mapped.
            List<DeviceListResponse> rows = mapper.toListResponses(List.of(reporting, silent));

            // Assert: the reporting Mac shows its report, the silent one only the requirement, after one lookup each.
            assertThat(rows.get(0).update().installState()).isEqualTo("downloading");
            assertThat(rows.get(0).update().pendingVersion()).isEqualTo("15.2");
            assertThat(rows.get(0).update().targetVersion()).isEqualTo("15.2");
            assertThat(rows.get(0).update().deadlineDay()).isEqualTo(LocalDate.of(2027, 1, 7));
            assertThat(rows.get(0).update().collectedAt()).isEqualTo(Instant.parse("2026-12-24T09:01:05Z"));
            assertThat(rows.get(1).update().installState()).isNull();
            assertThat(rows.get(1).update().pendingVersion()).isNull();
            assertThat(rows.get(1).update().targetVersion()).isEqualTo("15.2");
            assertThat(rows.get(1).update().deadlineDay()).isEqualTo(LocalDate.of(2027, 1, 7));
            assertThat(rows.get(1).update().collectedAt()).isNull();
            verify(deviceInventoryQueryService).findInventories(organizationId, pageIds,
                    DeviceInventoryKind.SOFTWARE_UPDATE);
            verify(deviceDeclarationQueryService).findAppliedUpdateEnforcement(organizationId);
        }

        /**
         * Purpose:
         * A Mac that reported its update state while the organization requires no update shows its report
         * without a required version or day.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-24
         * @updated 2026-12-24
         */
        @Test
        @DisplayName("Shows a reporting Mac's update state without a required version or day when none applies")
        void reportWithoutEnforcement_showsReportOnly() {
            // Arrange: one Mac that reported its update state; the organization's Macs apply no enforcement.
            UUID organizationId = UUID.randomUUID();
            Device reporting = Device.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .serialNumber("C02TEST0001").build();
            List<UUID> pageIds = List.of(reporting.getId());
            when(deviceInventoryQueryService.findInventories(organizationId, pageIds,
                    DeviceInventoryKind.SECURITY_INFO)).thenReturn(Map.of());
            when(deviceInventoryQueryService.findInventories(organizationId, pageIds,
                    DeviceInventoryKind.SOFTWARE_UPDATE)).thenReturn(Map.of(reporting.getId(), anUpdateReport()));
            when(deviceDeclarationQueryService.findAppliedUpdateEnforcement(organizationId))
                    .thenReturn(Optional.empty());

            // Act: the page is mapped.
            List<DeviceListResponse> rows = mapper.toListResponses(List.of(reporting));

            // Assert: the reported fields are filled and the required version and day are empty.
            assertThat(rows.getFirst().update().installState()).isEqualTo("downloading");
            assertThat(rows.getFirst().update().pendingVersion()).isEqualTo("15.2");
            assertThat(rows.getFirst().update().targetVersion()).isNull();
            assertThat(rows.getFirst().update().deadlineDay()).isNull();
            assertThat(rows.getFirst().update().collectedAt()).isEqualTo(Instant.parse("2026-12-24T09:01:05Z"));
        }

        /**
         * Purpose:
         * A row flags an encrypted Mac whose recovery key Ulak does not hold, and only that Mac.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("Flags an encrypted Mac without an escrowed key, not one with a key or with FileVault off")
        void encryptedMacWithoutKey_isFlagged() {
            // Arrange: three Macs with FileVault on, on with a key, and off; none has an owner. Only the second
            // Mac's key counts.
            UUID organizationId = UUID.randomUUID();
            Device encryptedWithoutKey = Device.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .serialNumber("C02TEST0001").build();
            Device encryptedWithKey = Device.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .serialNumber("C02TEST0002").build();
            Device notEncrypted = Device.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .serialNumber("C02TEST0003").build();
            List<UUID> pageIds = List.of(encryptedWithoutKey.getId(), encryptedWithKey.getId(), notEncrypted.getId());
            when(deviceInventoryQueryService.findInventories(organizationId, pageIds,
                    DeviceInventoryKind.SECURITY_INFO)).thenReturn(Map.of(
                            encryptedWithoutKey.getId(), aSecurityInfo(true),
                            encryptedWithKey.getId(), aSecurityInfo(true),
                            notEncrypted.getId(), aSecurityInfo(false)));
            when(deviceFileVaultKeyQueryService.findDevicesWithUsableKey(organizationId, pageIds))
                    .thenReturn(Set.of(encryptedWithKey.getId()));

            // Act: the page is mapped.
            List<DeviceListResponse> rows = mapper.toListResponses(
                    List.of(encryptedWithoutKey, encryptedWithKey, notEncrypted));

            // Assert: only the encrypted Mac without a key is flagged, after one lookup of each kind for the page.
            assertThat(rows).extracting(DeviceListResponse::fileVaultKeyMissing).containsExactly(true, false, false);
            verify(deviceInventoryQueryService).findInventories(organizationId, pageIds,
                    DeviceInventoryKind.SECURITY_INFO);
            verify(deviceFileVaultKeyQueryService).findDevicesWithUsableKey(organizationId, pageIds);
        }

        /**
         * Purpose:
         * The owners of a page are read in one lookup, each once, and the rows keep the page order.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Reads the owners of a page in one lookup and keeps the page order")
        void pageWithSharedOwner_readsOwnersOnce() {
            // Arrange
            UUID goneUserId = UUID.randomUUID();
            Device first = Device.builder().id(UUID.randomUUID()).serialNumber("C02TEST0001")
                    .ownerUserId(ownerUserId).build();
            Device unowned = Device.builder().id(UUID.randomUUID()).serialNumber("C02TEST0002").build();
            Device second = Device.builder().id(UUID.randomUUID()).serialNumber("C02TEST0003")
                    .ownerUserId(ownerUserId).build();
            Device goneOwner = Device.builder().id(UUID.randomUUID()).serialNumber("C02TEST0004")
                    .ownerUserId(goneUserId).build();
            User owner = User.builder().id(ownerUserId).email("owner@example.com").build();
            when(userQueryService.getUserEntitiesByIds(List.of(ownerUserId, goneUserId))).thenReturn(List.of(owner));

            // Act
            List<DeviceListResponse> rows = mapper.toListResponses(List.of(first, unowned, second, goneOwner));

            // Assert: one lookup for every owner on the page.
            verify(userQueryService).getUserEntitiesByIds(List.of(ownerUserId, goneUserId));
            // Assert: rows in page order, a shared owner on both, none on the unowned Mac, the id of a gone user.
            assertThat(rows).extracting(DeviceListResponse::serialNumber)
                    .containsExactly("C02TEST0001", "C02TEST0002", "C02TEST0003", "C02TEST0004");
            assertThat(rows.get(0).owner().email()).isEqualTo("owner@example.com");
            assertThat(rows.get(1).owner()).isNull();
            assertThat(rows.get(2).owner().email()).isEqualTo("owner@example.com");
            assertThat(rows.get(3).owner().id()).isEqualTo(goneUserId);
            assertThat(rows.get(3).owner().email()).isNull();
        }

        /**
         * Purpose:
         * An empty page maps to no rows and looks no user up.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An empty page has no rows and looks no user up")
        void emptyPage_hasNoRows() {
            // Act
            List<DeviceListResponse> rows = mapper.toListResponses(new ArrayList<>());

            // Assert
            assertThat(rows).isEmpty();
            verifyNoInteractions(userQueryService);
        }
    }

    /**
     * Purpose:
     * The owner response.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("toOwnerResponse")
    class ToOwnerResponse {

        /**
         * Purpose:
         * Every field is filled from the device and its owner's user.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Fills the device, its owner and the reported owner")
        void ownedDevice_fillsEveryField() {
            // Arrange
            Device device = anOwnedDevice();
            User owner = User.builder().id(ownerUserId).email("owner@example.com")
                    .profile(UserProfile.builder().firstName("Ayse").lastName("Yilmaz").build()).build();
            when(userQueryService.getUserEntitiesByIds(List.of(ownerUserId))).thenReturn(List.of(owner));

            // Act
            DeviceOwnerResponse response = mapper.toOwnerResponse(device);

            // Assert
            assertThat(response.deviceId()).isEqualTo(device.getId());
            assertThat(response.serialNumber()).isEqualTo("C02TEST0001");
            assertThat(response.suggestedOwnerEmail()).isEqualTo("reported@example.com");
            assertThat(response.owner().id()).isEqualTo(ownerUserId);
            assertThat(response.owner().firstName()).isEqualTo("Ayse");
            assertThat(response.owner().lastName()).isEqualTo("Yilmaz");
            assertThat(response.owner().email()).isEqualTo("owner@example.com");
        }

        /**
         * Purpose:
         * An owner whose user no longer exists keeps the id without names.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An owner whose user is gone keeps the id without names")
        void goneOwner_keepsIdOnly() {
            // Arrange
            Device device = anOwnedDevice();
            when(userQueryService.getUserEntitiesByIds(List.of(ownerUserId))).thenReturn(new ArrayList<>());

            // Act
            DeviceOwnerResponse response = mapper.toOwnerResponse(device);

            // Assert
            assertThat(response.owner().id()).isEqualTo(ownerUserId);
            assertThat(response.owner().email()).isNull();
            assertThat(response.owner().firstName()).isNull();
        }

        /**
         * Purpose:
         * A device without an owner has none in the response, and no user is looked up.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("A device without an owner has no owner")
        void unownedDevice_hasNoOwner() {
            // Arrange
            Device device = Device.builder().id(UUID.randomUUID()).serialNumber("C02TEST0002").build();

            // Act
            DeviceOwnerResponse response = mapper.toOwnerResponse(device);

            // Assert
            assertThat(response.owner()).isNull();
            assertThat(response.suggestedOwnerEmail()).isNull();
            verifyNoInteractions(userQueryService);
        }
    }

    /**
     * Purpose:
     * The audit values of an owner change.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("toOwnerAuditValues")
    class ToOwnerAuditValues {

        /**
         * Purpose:
         * The values name the serial and the owner, never the reported email.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Names the serial and the owner, never the reported email")
        void ownedDevice_namesSerialAndOwner() {
            // Arrange
            Device device = anOwnedDevice();

            // Act
            Map<String, Object> values = mapper.toOwnerAuditValues(device);

            // Assert
            assertThat(values).containsExactly(
                    Map.entry(DeviceConstant.AUDIT_FIELD_SERIAL_NUMBER, "C02TEST0001"),
                    Map.entry(DeviceConstant.AUDIT_FIELD_OWNER_USER_ID, ownerUserId));
        }
    }

    /**
     * Purpose:
     * The device page.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-24
     */
    @Nested
    @DisplayName("toDetailResponse")
    class ToDetailResponse {

        /**
         * Purpose:
         * Every field is filled from the device, its owner's user and its active enrollment.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-24
         */
        @Test
        @DisplayName("Fills every field from the device, its owner and its active enrollment")
        void enrolledOwnedDevice_fillsEveryField() {
            // Arrange
            Instant lastCheckIn = Instant.parse("2026-12-20T09:15:00Z");
            Instant created = Instant.parse("2026-12-19T10:00:00Z");
            Instant enrolled = Instant.parse("2026-12-19T10:05:00Z");
            Instant notAfter = Instant.parse("2027-12-19T10:00:00Z");
            Device device = Device.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID())
                    .serialNumber("C02TEST0001").udid("UDID-1").name("Ayse's MacBook").model("Mac14,2")
                    .osVersion("15.2").osBuild("24C101").ownerUserId(ownerUserId)
                    .suggestedOwnerEmail("reported@example.com").status(DeviceStatus.ENROLLED)
                    .lastCheckInAt(lastCheckIn).createdAt(created).build();
            DeviceEnrollment enrollment = DeviceEnrollment.builder().id(UUID.randomUUID())
                    .status(DeviceEnrollmentStatus.ACTIVE).enrolledAt(enrolled).identityCertificateNotAfter(notAfter)
                    .awaitingConfiguration(true).pushToken("push-token-that-must-never-be-shown").build();
            User owner = User.builder().id(ownerUserId).email("owner@example.com")
                    .profile(UserProfile.builder().firstName("Ayse").lastName("Yilmaz").build()).build();
            when(userQueryService.getUserEntitiesByIds(List.of(ownerUserId))).thenReturn(List.of(owner));
            when(deviceEnrollmentQueryService.findActiveEnrollment(device.getOrganizationId(), device.getId()))
                    .thenReturn(Optional.of(enrollment));
            Instant collected = Instant.parse("2026-12-20T09:01:05Z");
            DeviceInventory security = DeviceInventory.builder().kind(DeviceInventoryKind.SECURITY_INFO)
                    .data(Map.of(DeviceInventoryConstant.FIELD_FILEVAULT_ENABLED, true,
                            DeviceInventoryConstant.FIELD_FIREWALL_ENABLED, false,
                            DeviceInventoryConstant.FIELD_SYSTEM_INTEGRITY_PROTECTION_ENABLED, true))
                    .collectedAt(collected).build();
            when(deviceInventoryQueryService.findInventory(device.getOrganizationId(), device.getId(),
                    DeviceInventoryKind.SECURITY_INFO)).thenReturn(Optional.of(security));
            when(deviceBaselineQueryService.getEffectiveBaseline(device.getOrganizationId()))
                    .thenReturn(aBaseline("15.3"));
            when(deviceInventoryQueryService.findInventories(device.getOrganizationId(), List.of(device.getId()),
                    DeviceInventoryKind.SOFTWARE_UPDATE)).thenReturn(Map.of(device.getId(), anUpdateReport()));
            when(deviceDeclarationQueryService.findAppliedUpdateEnforcement(device.getOrganizationId()))
                    .thenReturn(Optional.of(anUpdateEnforcement()));

            // Act
            DeviceDetailResponse response = mapper.toDetailResponse(device);

            // Assert
            assertThat(response.id()).isEqualTo(device.getId());
            assertThat(response.serialNumber()).isEqualTo("C02TEST0001");
            assertThat(response.udid()).isEqualTo("UDID-1");
            assertThat(response.name()).isEqualTo("Ayse's MacBook");
            assertThat(response.model()).isEqualTo("Mac14,2");
            assertThat(response.osVersion()).isEqualTo("15.2");
            assertThat(response.osBuild()).isEqualTo("24C101");
            assertThat(response.suggestedOwnerEmail()).isEqualTo("reported@example.com");
            assertThat(response.status()).isEqualTo(DeviceStatus.ENROLLED);
            assertThat(response.lastCheckInAt()).isEqualTo(lastCheckIn);
            assertThat(response.createdAt()).isEqualTo(created);
            assertThat(response.owner().id()).isEqualTo(ownerUserId);
            assertThat(response.owner().firstName()).isEqualTo("Ayse");
            assertThat(response.owner().lastName()).isEqualTo("Yilmaz");
            assertThat(response.owner().email()).isEqualTo("owner@example.com");
            assertThat(response.activeEnrollment().id()).isEqualTo(enrollment.getId());
            assertThat(response.activeEnrollment().enrolledAt()).isEqualTo(enrolled);
            assertThat(response.activeEnrollment().certificateNotAfter()).isEqualTo(notAfter);
            assertThat(response.activeEnrollment().awaitingConfiguration()).isTrue();
            assertThat(response.security().fileVaultEnabled()).isTrue();
            assertThat(response.security().firewallEnabled()).isFalse();
            assertThat(response.security().systemIntegrityProtectionEnabled()).isTrue();
            assertThat(response.security().collectedAt()).isEqualTo(collected);
            assertThat(response.belowMinimumMacos()).isTrue();
            assertThat(response.fileVaultKeyMissing()).isTrue();
            assertThat(response.update().installState()).isEqualTo("downloading");
            assertThat(response.update().pendingVersion()).isEqualTo("15.2");
            assertThat(response.update().targetVersion()).isEqualTo("15.2");
            assertThat(response.update().deadlineDay()).isEqualTo(LocalDate.of(2027, 1, 7));
            assertThat(response.update().collectedAt()).isEqualTo(Instant.parse("2026-12-24T09:01:05Z"));
            assertThat(response.toString()).doesNotContain("push-token-that-must-never-be-shown");
        }

        /**
         * Purpose:
         * A Mac without an owner, an active enrollment, a security answer or a reported version shows
         * none of them, and no user is looked up.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-24
         */
        @Test
        @DisplayName("A Mac without owner, enrollment, security answer or version shows none of them")
        void unownedUnenrolledDevice_showsNeither() {
            // Arrange
            Device device = Device.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID())
                    .serialNumber("C02TEST0002").build();
            when(deviceEnrollmentQueryService.findActiveEnrollment(device.getOrganizationId(), device.getId()))
                    .thenReturn(Optional.empty());
            when(deviceInventoryQueryService.findInventory(device.getOrganizationId(), device.getId(),
                    DeviceInventoryKind.SECURITY_INFO)).thenReturn(Optional.empty());
            when(deviceBaselineQueryService.getEffectiveBaseline(device.getOrganizationId()))
                    .thenReturn(aBaseline("14.0"));

            // Act
            DeviceDetailResponse response = mapper.toDetailResponse(device);

            // Assert
            assertThat(response.owner()).isNull();
            assertThat(response.activeEnrollment()).isNull();
            assertThat(response.security()).isNull();
            assertThat(response.belowMinimumMacos()).isNull();
            assertThat(response.fileVaultKeyMissing()).isNull();
            assertThat(response.update()).isNull();
            verifyNoInteractions(userQueryService);
        }
    }

    /**
     * Purpose:
     * The security flags and the minimum version check of the device page.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-21
     * @updated 2026-12-21
     */
    @Nested
    @DisplayName("toDetailResponse security and minimum version")
    class ToDetailResponseSecurity {

        /**
         * Purpose:
         * A Mac on the minimum version is not flagged, and a stored value that is no boolean reads as
         * unknown rather than off.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-21
         * @updated 2026-12-21
         */
        @Test
        @DisplayName("Does not flag the minimum version itself and reads a non-boolean flag as unknown")
        void minimumVersionAndTextFlag_notFlaggedAndUnknown() {
            // Arrange
            Device device = Device.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID())
                    .serialNumber("C02TEST0003").osVersion("14.0.0").build();
            DeviceInventory security = DeviceInventory.builder().kind(DeviceInventoryKind.SECURITY_INFO)
                    .data(Map.of(DeviceInventoryConstant.FIELD_FILEVAULT_ENABLED, "On"))
                    .collectedAt(Instant.parse("2026-12-20T09:01:05Z")).build();
            when(deviceEnrollmentQueryService.findActiveEnrollment(device.getOrganizationId(), device.getId()))
                    .thenReturn(Optional.empty());
            when(deviceInventoryQueryService.findInventory(device.getOrganizationId(), device.getId(),
                    DeviceInventoryKind.SECURITY_INFO)).thenReturn(Optional.of(security));
            when(deviceBaselineQueryService.getEffectiveBaseline(device.getOrganizationId()))
                    .thenReturn(aBaseline("14.0"));

            // Act
            DeviceDetailResponse response = mapper.toDetailResponse(device);

            // Assert
            assertThat(response.belowMinimumMacos()).isFalse();
            assertThat(response.fileVaultKeyMissing()).isNull();
            assertThat(response.security().fileVaultEnabled()).isNull();
            assertThat(response.security().firewallEnabled()).isNull();
            assertThat(response.security().systemIntegrityProtectionEnabled()).isNull();
        }

        /**
         * Purpose:
         * An encrypted Mac whose recovery key Ulak holds is not flagged.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-22
         * @updated 2026-12-22
         */
        @Test
        @DisplayName("Does not flag an encrypted Mac whose recovery key Ulak holds")
        void encryptedMacWithKey_isNotFlagged() {
            // Arrange: a Mac that reported FileVault on.
            Device device = Device.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID())
                    .serialNumber("C02TEST0004").osVersion("15.2").build();
            when(deviceEnrollmentQueryService.findActiveEnrollment(device.getOrganizationId(), device.getId()))
                    .thenReturn(Optional.empty());
            when(deviceInventoryQueryService.findInventory(device.getOrganizationId(), device.getId(),
                    DeviceInventoryKind.SECURITY_INFO)).thenReturn(Optional.of(aSecurityInfo(true)));
            when(deviceBaselineQueryService.getEffectiveBaseline(device.getOrganizationId()))
                    .thenReturn(aBaseline("14.0"));

            when(deviceFileVaultKeyQueryService.findDevicesWithUsableKey(device.getOrganizationId(),
                    List.of(device.getId()))).thenReturn(Set.of(device.getId()));

            // Act: the device page is built with its key held by Ulak.
            DeviceDetailResponse response = mapper.toDetailResponse(device);

            // Assert: the Mac is not flagged.
            assertThat(response.fileVaultKeyMissing()).isFalse();
        }
    }

    /**
     * Purpose:
     * The rows of a Mac's command history.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     */
    @Nested
    @DisplayName("toCommandResponses")
    class ToCommandResponses {

        /**
         * Purpose:
         * Every field of a row is filled, the requesters of a page are read once, the error codes come from
         * the stored ErrorChain, and no payload, result or ErrorChain text reaches the row.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("Fills every field, reads requesters once and never carries the Mac's plists")
        void pageOfCommands_fillsEveryFieldWithoutPlists() {
            // Arrange
            Instant created = Instant.parse("2026-12-20T09:00:00Z");
            Instant sent = Instant.parse("2026-12-20T09:01:00Z");
            Instant completed = Instant.parse("2026-12-20T09:01:05Z");
            DeviceCommand failed = DeviceCommand.builder().id(UUID.randomUUID())
                    .requestType(DeviceCommandRequestType.DEVICE_LOCK).status(DeviceCommandStatus.ERROR)
                    .requestedByUserId(ownerUserId).createdAt(created).sentAt(sent).completedAt(completed)
                    .payloadPlistEncrypted("payload-that-must-never-be-shown")
                    .errorChain("error-chain-that-must-never-be-shown")
                    .lockPinEncrypted("pin-that-must-never-be-shown").build();
            DeviceCommand automatic = DeviceCommand.builder().id(UUID.randomUUID())
                    .requestType(DeviceCommandRequestType.SECURITY_INFO).status(DeviceCommandStatus.ACKNOWLEDGED)
                    .createdAt(created).resultPlistEncrypted("result-that-must-never-be-shown").build();
            DeviceCommand again = DeviceCommand.builder().id(UUID.randomUUID())
                    .requestType(DeviceCommandRequestType.DEVICE_INFORMATION).status(DeviceCommandStatus.QUEUED)
                    .requestedByUserId(ownerUserId).createdAt(created).build();
            User requester = User.builder().id(ownerUserId).email("owner@example.com")
                    .profile(UserProfile.builder().firstName("Ayse").lastName("Yilmaz").build()).build();
            when(userQueryService.getUserEntitiesByIds(List.of(ownerUserId))).thenReturn(List.of(requester));
            when(appleMdmPlistHelper.readErrorChain("error-chain-that-must-never-be-shown")).thenReturn(List.of(
                    new DeviceErrorChainEntry("MCMDMErrorDomain", 12021L),
                    new DeviceErrorChainEntry("MDMClientError", 4L)));

            // Act
            List<DeviceCommandResponse> rows = mapper.toCommandResponses(List.of(failed, automatic, again));

            // Assert: one lookup for the requester shared by two commands.
            verify(userQueryService).getUserEntitiesByIds(List.of(ownerUserId));
            // Assert: every field of the failed command.
            DeviceCommandResponse row = rows.getFirst();
            assertThat(row.id()).isEqualTo(failed.getId());
            assertThat(row.requestType()).isEqualTo(DeviceCommandRequestType.DEVICE_LOCK);
            assertThat(row.status()).isEqualTo(DeviceCommandStatus.ERROR);
            assertThat(row.createdAt()).isEqualTo(created);
            assertThat(row.sentAt()).isEqualTo(sent);
            assertThat(row.completedAt()).isEqualTo(completed);
            assertThat(row.errorReported()).isTrue();
            assertThat(row.errorCodes()).hasSize(2);
            assertThat(row.errorCodes().getFirst().errorDomain()).isEqualTo("MCMDMErrorDomain");
            assertThat(row.errorCodes().getFirst().errorCode()).isEqualTo(12021L);
            assertThat(row.errorCodes().get(1).errorDomain()).isEqualTo("MDMClientError");
            assertThat(row.errorCodes().get(1).errorCode()).isEqualTo(4L);
            assertThat(row.requestedBy().id()).isEqualTo(ownerUserId);
            assertThat(row.requestedBy().firstName()).isEqualTo("Ayse");
            assertThat(row.requestedBy().lastName()).isEqualTo("Yilmaz");
            assertThat(row.requestedBy().email()).isEqualTo("owner@example.com");
            // Assert: an automatic command has no requester and no error, the order is kept.
            assertThat(rows.get(1).requestedBy()).isNull();
            assertThat(rows.get(1).errorReported()).isFalse();
            assertThat(rows.get(1).errorCodes()).isEmpty();
            assertThat(rows.get(2).id()).isEqualTo(again.getId());
            assertThat(rows.toString()).doesNotContain("must-never-be-shown");
        }

        /**
         * Purpose:
         * An empty page maps to no rows and looks no user up.
         *
         * @docType STANDARD
         * @author Merthan Tukus
         * @since 2026-12-20
         * @updated 2026-12-20
         */
        @Test
        @DisplayName("An empty page has no rows and looks no user up")
        void emptyPage_hasNoRows() {
            // Act
            List<DeviceCommandResponse> rows = mapper.toCommandResponses(new ArrayList<>());

            // Assert
            assertThat(rows).isEmpty();
            verifyNoInteractions(userQueryService);
        }
    }

    @Nested
    @DisplayName("toAssetEntries")
    class ToAssetEntries {

        @Test
        @DisplayName("Each Mac keeps its serial, name, model and owner id, in order, without an owner lookup")
        void macs_keepTheirFieldsInOrder() {
            // Arrange: a named Mac with an owner and a Mac without either.
            UUID ownerUserId = UUID.randomUUID();
            Device named = Device.builder().id(UUID.randomUUID()).serialNumber("C02TEST0001").name("MacBook")
                    .model("MacBook Pro").ownerUserId(ownerUserId).build();
            Device bare = Device.builder().id(UUID.randomUUID()).serialNumber("C02TEST0002").build();

            // Act: the Macs are mapped for another domain.
            List<DeviceAssetEntry> entries = mapper.toAssetEntries(List.of(named, bare));

            // Assert: one entry per Mac in the same order, and no user was read.
            assertThat(entries).containsExactly(
                    new DeviceAssetEntry("C02TEST0001", "MacBook", "MacBook Pro", ownerUserId),
                    new DeviceAssetEntry("C02TEST0002", null, null, null));
            verifyNoInteractions(userQueryService);
        }
    }

    @Nested
    @DisplayName("toPostureEntries")
    class ToPostureEntries {

        @Test
        @DisplayName("A Mac keeps its reported switches; a Mac without SecurityInfo and a malformed value stay null")
        void reportedSwitches_areKeptAndTheRestStayNull() {
            // Arrange: one Mac reported FileVault on, the firewall off, SIP as text; the other reported nothing.
            Instant lastCheckInAt = Instant.parse("2026-12-20T09:00:00Z");
            UUID organizationId = UUID.randomUUID();
            Device reporting = Device.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .serialNumber("C02TEST0001").osVersion("15.2").lastCheckInAt(lastCheckInAt).build();
            Device silent = Device.builder().id(UUID.randomUUID()).organizationId(organizationId)
                    .serialNumber("C02TEST0002").build();
            DeviceInventory securityInfo = DeviceInventory.builder().deviceId(reporting.getId())
                    .kind(DeviceInventoryKind.SECURITY_INFO)
                    .data(Map.of("FDE_Enabled", true, "FirewallSettings.FirewallEnabled", false,
                            "SystemIntegrityProtectionEnabled", "yes"))
                    .build();
            List<UUID> macIds = List.of(reporting.getId(), silent.getId());
            when(deviceInventoryQueryService.findInventories(organizationId, macIds,
                    DeviceInventoryKind.SECURITY_INFO)).thenReturn(Map.of(reporting.getId(), securityInfo));
            when(deviceFileVaultKeyQueryService.findDevicesWithUsableKey(organizationId, macIds))
                    .thenReturn(Set.of(reporting.getId()));

            // Act: the Macs are mapped for the device rules.
            List<DevicePostureEntry> entries = mapper.toPostureEntries(List.of(reporting, silent));

            // Assert: booleans are kept, the text value and every unreported value are null; only the first
            // Mac's recovery key is held by Ulak.
            assertThat(entries).containsExactly(
                    new DevicePostureEntry(reporting.getId(), "C02TEST0001", "15.2", lastCheckInAt, true, false, null,
                            null, null, true),
                    new DevicePostureEntry(silent.getId(), "C02TEST0002", null, null, null, null, null, null,
                            null, false));
        }
    }

    @Nested
    @DisplayName("toInstalledAppResponses")
    class ToInstalledAppResponses {

        @Test
        @DisplayName("Fills every field of each app, in the order the apps come, without a user lookup")
        void apps_fillEveryFieldInOrder() {
            // Arrange: an app with every value and an app the Mac reported without identifier or version.
            Instant collectedAt = Instant.parse("2026-12-21T08:00:00Z");
            DeviceInstalledApp safari = DeviceInstalledApp.builder().id(UUID.randomUUID())
                    .organizationId(UUID.randomUUID()).deviceId(UUID.randomUUID()).bundleId("com.apple.Safari")
                    .name("Safari").version("18.2").collectedAt(collectedAt).build();
            DeviceInstalledApp legacy = DeviceInstalledApp.builder().id(UUID.randomUUID()).name("Legacy Tool")
                    .collectedAt(collectedAt).build();

            // Act
            List<DeviceInstalledAppResponse> rows = mapper.toInstalledAppResponses(List.of(safari, legacy));

            // Assert: one row per app in the same order, every field copied, and no user was read.
            assertThat(rows).containsExactly(
                    DeviceInstalledAppResponse.builder().id(safari.getId()).bundleId("com.apple.Safari")
                            .name("Safari").version("18.2").collectedAt(collectedAt).build(),
                    DeviceInstalledAppResponse.builder().id(legacy.getId()).bundleId(null).name("Legacy Tool")
                            .version(null).collectedAt(collectedAt).build());
            verifyNoInteractions(userQueryService);
        }

        @Test
        @DisplayName("An empty page has no rows")
        void emptyPage_hasNoRows() {
            // Act
            List<DeviceInstalledAppResponse> rows = mapper.toInstalledAppResponses(new ArrayList<>());

            // Assert
            assertThat(rows).isEmpty();
        }
    }

    @Nested
    @DisplayName("Handing the installed app versions to the compliance check")
    class ToInstalledAppEntries {

        @Test
        @DisplayName("Copies the Mac, the bundle id and the version of each app, in the order the apps come")
        void apps_copyMacBundleAndVersionInOrder() {
            // Arrange: Chrome with a version on one Mac and Zoom without a version on another.
            UUID firstMac = UUID.randomUUID();
            UUID secondMac = UUID.randomUUID();
            DeviceInstalledApp chrome = DeviceInstalledApp.builder().id(UUID.randomUUID()).deviceId(firstMac)
                    .bundleId("com.google.Chrome").name("Google Chrome").version("120.0.6099.71").build();
            DeviceInstalledApp zoom = DeviceInstalledApp.builder().id(UUID.randomUUID()).deviceId(secondMac)
                    .bundleId("us.zoom.xos").name("zoom.us").build();

            // Act
            List<DeviceInstalledAppEntry> entries = mapper.toInstalledAppEntries(List.of(chrome, zoom));

            // Assert: one entry per app in the same order, every carried field copied.
            assertThat(entries).containsExactly(
                    new DeviceInstalledAppEntry(firstMac, "com.google.Chrome", "120.0.6099.71"),
                    new DeviceInstalledAppEntry(secondMac, "us.zoom.xos", null));
        }
    }

    @Nested
    @DisplayName("Mapping a Mac with its open findings")
    class ToComplianceResponse {

        @Test
        @DisplayName("Every field of every finding is carried, in Kazan's order, with the count of findings")
        void macWithFindings_carriesEveryFieldAndTheCount() {
            // Arrange: a Mac for which Kazan holds two open findings.
            Device device = Device.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID())
                    .serialNumber("C02A").build();
            Instant openedAt = Instant.parse("2026-12-22T09:00:00Z");
            ComplianceDeviceFindingInternal fileVault = ComplianceDeviceFindingInternal.builder()
                    .ticketKey("OPS-4").title("Mac C02A fails the device rule FILEVAULT")
                    .ruleKey(ComplianceDeviceRuleKey.FILEVAULT).priority(TicketPriority.P1).openedAt(openedAt).build();
            ComplianceDeviceFindingInternal firewall = ComplianceDeviceFindingInternal.builder()
                    .ticketKey("OPS-9").title("Mac C02A fails the device rule FIREWALL")
                    .ruleKey(ComplianceDeviceRuleKey.FIREWALL).priority(TicketPriority.P1).openedAt(openedAt).build();
            when(complianceDeviceFindingQueryService.getOpenFindingsBySerialNumber(device.getOrganizationId(),
                    List.of("C02A"))).thenReturn(Map.of("C02A", List.of(fileVault, firewall)));

            // Act
            DeviceComplianceResponse compliance = mapper.toComplianceResponse(device);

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
            // Arrange: Kazan holds no open finding for the Mac.
            Device device = Device.builder().id(UUID.randomUUID()).organizationId(UUID.randomUUID())
                    .serialNumber("C02B").build();
            when(complianceDeviceFindingQueryService.getOpenFindingsBySerialNumber(device.getOrganizationId(),
                    List.of("C02B"))).thenReturn(Map.of("C02B", List.of()));

            // Act
            DeviceComplianceResponse compliance = mapper.toComplianceResponse(device);

            // Assert
            assertThat(compliance.openFindingCount()).isZero();
            assertThat(compliance.openFindings()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Mapping a page of Macs with their open findings")
    class ToComplianceResponses {

        @Test
        @DisplayName("Kazan is asked once for every Mac on the page, and each Mac gets its own findings in page order")
        void pageOfMacs_readsFindingsOnceInPageOrder() {
            // Arrange: two Macs of the organization, only the second with an open finding.
            UUID organizationId = UUID.randomUUID();
            Device first = Device.builder().id(UUID.randomUUID()).organizationId(organizationId).serialNumber("C02A")
                    .build();
            Device second = Device.builder().id(UUID.randomUUID()).organizationId(organizationId).serialNumber("C02B")
                    .build();
            Instant openedAt = Instant.parse("2026-12-23T10:00:00Z");
            ComplianceDeviceFindingInternal sip = ComplianceDeviceFindingInternal.builder()
                    .ticketKey("OPS-12").title("Mac C02B fails the device rule SIP")
                    .ruleKey(ComplianceDeviceRuleKey.SIP).priority(TicketPriority.P1).openedAt(openedAt).build();
            when(complianceDeviceFindingQueryService.getOpenFindingsBySerialNumber(organizationId,
                    List.of("C02A", "C02B"))).thenReturn(Map.of("C02A", List.of(), "C02B", List.of(sip)));

            // Act
            List<DeviceComplianceResponse> rows = mapper.toComplianceResponses(List.of(first, second));

            // Assert: one row per Mac in page order, every field of the finding carried.
            assertThat(rows).containsExactly(
                    DeviceComplianceResponse.builder().deviceId(first.getId()).openFindingCount(0)
                            .openFindings(List.of()).build(),
                    DeviceComplianceResponse.builder().deviceId(second.getId()).openFindingCount(1)
                            .openFindings(List.of(DeviceFindingEmbeddedResponse.builder().ticketKey("OPS-12")
                                    .title("Mac C02B fails the device rule SIP").ruleKey(ComplianceDeviceRuleKey.SIP)
                                    .priority(TicketPriority.P1).openedAt(openedAt).build()))
                            .build());
        }

        @Test
        @DisplayName("An empty page has no rows and does not ask Kazan")
        void emptyPage_hasNoRowsAndAsksNothing() {
            // Act
            List<DeviceComplianceResponse> rows = mapper.toComplianceResponses(new ArrayList<>());

            // Assert
            assertThat(rows).isEmpty();
            verifyNoInteractions(complianceDeviceFindingQueryService);
        }
    }

    @Nested
    @DisplayName("Mapping the verdicts of Cloudflare's posture check to Cloudflare's answer")
    class ToPostureCheckResponse {

        @Test
        @DisplayName("Each verdict becomes its score in verdict order: 100 for a passing Mac, 0 for a failing Mac, "
                + "and 0 with an empty Ulak device ID for an unknown device")
        void verdicts_becomeScoresInOrder() {
            // Arrange: a passing Mac, a failing Mac and a device no Mac matched.
            UUID passingMacId = UUID.randomUUID();
            UUID failingMacId = UUID.randomUUID();
            List<DevicePostureVerdict> verdicts = List.of(
                    new DevicePostureVerdict("cf-pass", passingMacId, true),
                    new DevicePostureVerdict("cf-fail", failingMacId, false),
                    new DevicePostureVerdict("cf-unknown", null, false));

            // Act
            DevicePostureCheckResponse response = mapper.toPostureCheckResponse(verdicts);

            // Assert: one score per device in verdict order, every field carried.
            assertThat(response.scores()).containsExactly(
                    Map.entry("cf-pass", DevicePostureScoreResponse.builder()
                            .ulakDeviceId(passingMacId.toString()).score(100).build()),
                    Map.entry("cf-fail", DevicePostureScoreResponse.builder()
                            .ulakDeviceId(failingMacId.toString()).score(0).build()),
                    Map.entry("cf-unknown", DevicePostureScoreResponse.builder()
                            .ulakDeviceId("").score(0).build()));
        }

        @Test
        @DisplayName("No verdict gives an empty answer")
        void noVerdicts_giveEmptyAnswer() {
            // Act
            DevicePostureCheckResponse response = mapper.toPostureCheckResponse(List.of());

            // Assert
            assertThat(response.scores()).isEmpty();
        }
    }
}
