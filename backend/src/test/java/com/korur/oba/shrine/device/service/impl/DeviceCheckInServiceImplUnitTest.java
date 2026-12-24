package com.korur.oba.shrine.device.service.impl;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.connect.apple.helper.AppleMdmPlistHelper;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.GoneException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.service.AESEncryptionService;
import com.korur.oba.shrine.device.constant.DeviceCheckInConstant;
import com.korur.oba.shrine.device.constant.service.DeviceCheckInServiceLogConstant;
import com.korur.oba.shrine.device.dto.DeviceCheckInMessage;
import com.korur.oba.shrine.device.dto.DeviceCommandDelivery;
import com.korur.oba.shrine.device.dto.DeviceConnectMessage;
import com.korur.oba.shrine.device.dto.DeviceInformationReport;
import com.korur.oba.shrine.device.dto.DeviceInstalledAppReport;
import com.korur.oba.shrine.device.dto.DeviceSecurityReport;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceCommand;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceCheckInMessageType;
import com.korur.oba.shrine.device.enums.DeviceCommandRequestType;
import com.korur.oba.shrine.device.service.DeviceBaselineDeliveryService;
import com.korur.oba.shrine.device.service.DeviceDeclarationQueryService;
import com.korur.oba.shrine.device.service.DeviceDeclarationStatusService;
import com.korur.oba.shrine.device.service.DeviceFileVaultKeyService;
import com.korur.oba.shrine.device.service.DeviceInventoryService;
import com.korur.oba.shrine.device.service.DeviceRetireService;
import com.korur.oba.shrine.device.service.DeviceWarpProfileService;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceConnectStatus;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.mapper.DeviceEnrollmentMapper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.service.DeviceProfileService;
import com.korur.oba.shrine.device.validator.DeviceCheckInValidator;

/**
 * Unit tests of the enrollment state machine of a Mac's check-in.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("Handling a Mac's check-in")
class DeviceCheckInServiceImplUnitTest {

    private static final UUID ORGANIZATION_ID = UUID.randomUUID();
    private static final UUID CONNECTION_ID = UUID.randomUUID();
    private static final UUID DEVICE_ID = UUID.randomUUID();
    private static final String TOPIC = "com.apple.mgmt.External.test-topic";
    private static final String SERIAL = "C02TESTSERIAL";
    private static final String UDID = "UDID-OF-THE-TEST-MAC";
    private static final String PUSH_TOKEN = "00aa11bb";
    private static final String PUSH_MAGIC = "magic-of-the-test-mac";

    @Mock
    private DeviceRepository deviceRepository;
    @Mock
    private DeviceEnrollmentRepository deviceEnrollmentRepository;
    @Mock
    private DeviceCommandRepository deviceCommandRepository;
    @Mock
    private DeviceEnrollmentRequestRepository deviceEnrollmentRequestRepository;
    @Mock
    private AppleConnectionQueryService appleConnectionQueryService;
    @Mock
    private AuditService auditService;
    @Mock
    private AuditLogMapper auditLogMapper;
    @Mock
    private AESEncryptionService aesEncryptionService;
    @Mock
    private AppleMdmPlistHelper appleMdmPlistHelper;
    @Mock
    private DeviceInventoryService deviceInventoryService;
    @Mock
    private DeviceDeclarationQueryService deviceDeclarationQueryService;
    @Mock
    private DeviceDeclarationStatusService deviceDeclarationStatusService;
    @Mock
    private DeviceProfileService deviceProfileService;
    @Mock
    private DeviceRetireService deviceRetireService;
    @Mock
    private DeviceFileVaultKeyService deviceFileVaultKeyService;
    @Mock
    private DeviceBaselineDeliveryService deviceBaselineDeliveryService;
    @Mock
    private DeviceWarpProfileService deviceWarpProfileService;
    @Mock
    private LoggingService loggingService;
    @Mock
    private X509Certificate deviceCaCertificate;

    private DeviceCheckInServiceImpl service;
    private Device device;

    @BeforeEach
    void setUp() {
        service = new DeviceCheckInServiceImpl(deviceRepository, deviceEnrollmentRepository, deviceCommandRepository,
                deviceEnrollmentRequestRepository, new DeviceEnrollmentMapper(),
                new DeviceCheckInValidator(loggingService), appleConnectionQueryService, auditService, auditLogMapper,
                aesEncryptionService, appleMdmPlistHelper, deviceInventoryService, deviceDeclarationQueryService,
                deviceDeclarationStatusService, deviceProfileService, deviceRetireService,
                deviceFileVaultKeyService, deviceBaselineDeliveryService, deviceWarpProfileService, loggingService);
        device = Device.builder().organizationId(ORGANIZATION_ID).serialNumber(SERIAL).build();
        device.setId(DEVICE_ID);
        when(deviceRepository.findByIdAndOrganizationIdForUpdate(DEVICE_ID, ORGANIZATION_ID))
                .thenReturn(Optional.of(device));
        when(appleConnectionQueryService.findDeviceConnection(CONNECTION_ID)).thenReturn(
                Optional.of(new AppleDeviceConnection(CONNECTION_ID, ORGANIZATION_ID, false,
                        deviceCaCertificate, TOPIC)));
    }

    private DeviceEnrollment enrollment(DeviceEnrollmentStatus status, UUID renewsEnrollmentId) {
        DeviceEnrollment enrollment = DeviceEnrollment.builder()
                .organizationId(ORGANIZATION_ID)
                .deviceId(DEVICE_ID)
                .status(status)
                .attestedSerialNumber(SERIAL)
                .attestedUdid(UDID)
                .renewsEnrollmentId(renewsEnrollmentId)
                .build();
        enrollment.setId(UUID.randomUUID());
        when(deviceEnrollmentRepository.findByIdAndOrganizationId(enrollment.getId(), ORGANIZATION_ID))
                .thenReturn(Optional.of(enrollment));
        return enrollment;
    }

    /** The enrollment is still PENDING or AUTHENTICATED when the TokenUpdate decides on the baseline lock. */
    private void unpromotedBeforeLock(DeviceEnrollment enrollment) {
        when(deviceEnrollmentRepository.existsByIdAndOrganizationIdAndStatusIn(eq(enrollment.getId()),
                eq(ORGANIZATION_ID), anyCollection())).thenReturn(true);
    }

    private void activeEnrollmentIs(DeviceEnrollment active) {
        when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(DEVICE_ID, ORGANIZATION_ID,
                DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.ofNullable(active));
    }

    private static UlakDevicePrincipal principal(DeviceEnrollment enrollment) {
        return new UlakDevicePrincipal(ORGANIZATION_ID, CONNECTION_ID, DEVICE_ID, enrollment.getId());
    }

    private static DeviceCheckInMessage authenticate(String serialNumber, String udid) {
        return new DeviceCheckInMessage(DeviceCheckInMessageType.AUTHENTICATE, TOPIC, serialNumber, udid,
                "Mac14,2", "15.2", "24C101", "Test Mac", null, null, false, false, null, null);
    }

    private static DeviceCheckInMessage tokenUpdate(String topic, boolean userChannel) {
        return new DeviceCheckInMessage(DeviceCheckInMessageType.TOKEN_UPDATE, topic, null, null, null, null, null,
                null, PUSH_TOKEN, PUSH_MAGIC, true, userChannel, null, null);
    }

    private static DeviceCheckInMessage declarativeManagement(boolean userChannel) {
        return declarativeManagement(userChannel, "tokens", null);
    }

    private static DeviceCheckInMessage declarativeManagement(boolean userChannel, String endpoint,
            String statusReport) {
        return new DeviceCheckInMessage(DeviceCheckInMessageType.DECLARATIVE_MANAGEMENT, null, null, null, null,
                null, null, null, null, null, false, userChannel, endpoint, statusReport);
    }

    private static DeviceCheckInMessage checkOut() {
        return new DeviceCheckInMessage(DeviceCheckInMessageType.CHECK_OUT, null, null, null, null, null, null,
                null, null, null, false, false, null, null);
    }

    @Nested
    @DisplayName("authenticate")
    class Authenticate {

        @Test
        @DisplayName("A PENDING enrollment with the attested serial and UDID becomes AUTHENTICATED and is audited")
        void pendingEnrollment_becomesAuthenticated() {
            // Arrange
            DeviceEnrollment pending = enrollment(DeviceEnrollmentStatus.PENDING, null);

            // Act
            service.authenticate(principal(pending), authenticate(SERIAL, UDID));

            // Assert
            assertEquals(DeviceEnrollmentStatus.AUTHENTICATED, pending.getStatus());
            assertEquals("15.2", device.getOsVersion());
            assertEquals("Test Mac", device.getName());
            assertNotNull(device.getLastCheckInAt());
            assertEquals(DeviceStatus.PENDING, device.getStatus());
            verify(auditLogMapper).toRequest(eq(ORGANIZATION_ID), eq(null),
                    eq(DeviceCheckInConstant.AUDIT_ACTION_AUTHENTICATED), eq(DeviceCheckInConstant.AUDIT_ENTITY_TYPE),
                    eq(pending.getId()), any(), any());
            verify(auditService).logInCurrentTransaction(any());
        }

        @Test
        @DisplayName("UserAuthenticate answers 410 and locks nothing")
        void userAuthenticate_throwsGone() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCheckInMessage message = new DeviceCheckInMessage(DeviceCheckInMessageType.USER_AUTHENTICATE,
                    TOPIC, null, null, null, null, null, null, null, null, false, false, null, null);

            // Act and Assert
            assertThrows(GoneException.class, () -> service.authenticate(principal(active), message));
            verifyNoInteractions(deviceRepository, auditService);
        }

        @Test
        @DisplayName("Another serial number or UDID answers 401 and leaves the enrollment PENDING")
        void otherIdentity_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment pending = enrollment(DeviceEnrollmentStatus.PENDING, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class,
                    () -> service.authenticate(principal(pending), authenticate(SERIAL, "ANOTHER-UDID")));
            assertEquals(DeviceEnrollmentStatus.PENDING, pending.getStatus());
            verifyNoInteractions(auditService);
        }

        @Test
        @DisplayName("Authenticate on an ACTIVE enrollment answers 401")
        void activeEnrollment_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class,
                    () -> service.authenticate(principal(active), authenticate(SERIAL, UDID)));
            assertEquals(DeviceEnrollmentStatus.ACTIVE, active.getStatus());
        }
    }

    @Nested
    @DisplayName("updateToken")
    class UpdateToken {

        @Test
        @DisplayName("The first TokenUpdate makes the enrollment ACTIVE and replaces the older one, keeping its lock")
        void firstTokenUpdate_promotesAndReplaces() {
            // Arrange
            DeviceEnrollment older = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceEnrollment authenticated = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);
            activeEnrollmentIs(older);

            // Act
            service.updateToken(principal(authenticated), tokenUpdate(TOPIC, false));

            // Assert
            assertEquals(DeviceEnrollmentStatus.INACTIVE, older.getStatus());
            assertEquals(DeviceDeactivationReason.REPLACED, older.getDeactivationReason());
            verify(deviceEnrollmentRepository).saveAndFlush(older);
            verify(deviceCommandRepository).moveOpenCommands(eq(older.getId()), eq(authenticated.getId()),
                    anyCollection(), anyCollection(), any());
            verify(deviceCommandRepository).cancelOpenCommands(eq(older.getId()), anyCollection(),
                    eq(DeviceCommandStatus.CANCELED), any());
            assertEquals(DeviceEnrollmentStatus.ACTIVE, authenticated.getStatus());
            assertNotNull(authenticated.getEnrolledAt());
            assertEquals(PUSH_TOKEN, authenticated.getPushToken());
            assertEquals(PUSH_MAGIC, authenticated.getPushMagic());
            assertEquals(TOPIC, authenticated.getPushTopic());
            assertTrue(authenticated.isAwaitingConfiguration());
            assertEquals(DeviceStatus.ENROLLED, device.getStatus());
            verify(auditLogMapper).toRequest(eq(ORGANIZATION_ID), eq(null),
                    eq(DeviceCheckInConstant.AUDIT_ACTION_ACTIVATED), eq(DeviceCheckInConstant.AUDIT_ENTITY_TYPE),
                    eq(authenticated.getId()), any(), any());
            verify(auditLogMapper).toRequest(eq(ORGANIZATION_ID), eq(null),
                    eq(DeviceCheckInConstant.AUDIT_ACTION_ENDED), eq(DeviceCheckInConstant.AUDIT_ENTITY_TYPE),
                    eq(older.getId()), any(), any());
        }

        @Test
        @DisplayName("The first TokenUpdate of a Mac's first enrollment promotes it without ending another")
        void firstEnrollment_promotesWithoutEnding() {
            // Arrange
            DeviceEnrollment authenticated = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);
            activeEnrollmentIs(null);

            // Act
            service.updateToken(principal(authenticated), tokenUpdate(TOPIC, false));

            // Assert
            assertEquals(DeviceEnrollmentStatus.ACTIVE, authenticated.getStatus());
            verify(deviceEnrollmentRepository, never()).saveAndFlush(any());
            verifyNoInteractions(deviceCommandRepository);
        }

        @Test
        @DisplayName("The TokenUpdate that makes an enrollment ACTIVE queues its first inventory")
        void firstTokenUpdate_queuesInventory() {
            // Arrange
            DeviceEnrollment authenticated = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);
            activeEnrollmentIs(null);

            // Act
            service.updateToken(principal(authenticated), tokenUpdate(TOPIC, false));

            // Assert
            verify(deviceInventoryService).queueInventory(ORGANIZATION_ID, DEVICE_ID);
        }

        @Test
        @DisplayName("The TokenUpdate that makes an enrollment ACTIVE delivers the baseline before the first inventory")
        void firstTokenUpdate_deliversBaselineBeforeInventory() {
            // Arrange: a Mac enrolling for the first time.
            DeviceEnrollment authenticated = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);
            activeEnrollmentIs(null);

            // Act
            service.updateToken(principal(authenticated), tokenUpdate(TOPIC, false));

            // Assert: the baseline is queued first, so the first profile list already sees the installs.
            InOrder inOrder = inOrder(deviceBaselineDeliveryService, deviceInventoryService);
            inOrder.verify(deviceBaselineDeliveryService).deliverToNewMac(ORGANIZATION_ID, DEVICE_ID,
                    authenticated.getId());
            inOrder.verify(deviceInventoryService).queueInventory(ORGANIZATION_ID, DEVICE_ID);
        }

        @Test
        @DisplayName("A TokenUpdate that may promote the enrollment takes the baseline lock before the device-row lock")
        void promotingTokenUpdate_locksBaselineBeforeDeviceRow() {
            // Arrange: an AUTHENTICATED enrollment, which this TokenUpdate promotes.
            DeviceEnrollment authenticated = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);
            activeEnrollmentIs(null);
            unpromotedBeforeLock(authenticated);

            // Act
            service.updateToken(principal(authenticated), tokenUpdate(TOPIC, false));

            // Assert: the same order as a baseline change, so neither can deadlock the other.
            InOrder inOrder = inOrder(deviceBaselineDeliveryService, deviceRepository);
            inOrder.verify(deviceBaselineDeliveryService).lockBaseline(ORGANIZATION_ID);
            inOrder.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(DEVICE_ID, ORGANIZATION_ID);
            inOrder.verify(deviceBaselineDeliveryService).deliverToNewMac(ORGANIZATION_ID, DEVICE_ID,
                    authenticated.getId());
        }

        @Test
        @DisplayName("A TokenUpdate of a pending renewal takes the baseline lock before the device-row lock")
        void pendingRenewal_locksBaselineBeforeDeviceRow() {
            // Arrange: a renewal that skipped Authenticate, of the Mac's ACTIVE enrollment.
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceEnrollment renewal = enrollment(DeviceEnrollmentStatus.PENDING, active.getId());
            activeEnrollmentIs(active);
            unpromotedBeforeLock(renewal);

            // Act
            service.updateToken(principal(renewal), tokenUpdate(TOPIC, false));

            // Assert
            InOrder inOrder = inOrder(deviceBaselineDeliveryService, deviceRepository);
            inOrder.verify(deviceBaselineDeliveryService).lockBaseline(ORGANIZATION_ID);
            inOrder.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(DEVICE_ID, ORGANIZATION_ID);
        }

        @Test
        @DisplayName("A TokenUpdate on an ACTIVE enrollment delivers no baseline again")
        void repeatedTokenUpdate_deliversNoBaseline() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);

            // Act
            service.updateToken(principal(active), tokenUpdate(TOPIC, false));

            // Assert: the enrollment was not unpromoted before the lock, so no baseline lock and no delivery.
            verifyNoInteractions(deviceBaselineDeliveryService);
        }

        @Test
        @DisplayName("A TokenUpdate decides on the baseline lock without loading the enrollment it re-reads under "
                + "the device-row lock")
        void promotingTokenUpdate_loadsTheEnrollmentOnlyUnderTheDeviceRowLock() {
            // Arrange: an AUTHENTICATED enrollment, which this TokenUpdate promotes.
            DeviceEnrollment authenticated = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);
            activeEnrollmentIs(null);
            unpromotedBeforeLock(authenticated);

            // Act
            service.updateToken(principal(authenticated), tokenUpdate(TOPIC, false));

            // Assert: the only load of the enrollment comes after the device-row lock, so it is current.
            InOrder inOrder = inOrder(deviceEnrollmentRepository, deviceRepository);
            inOrder.verify(deviceEnrollmentRepository).existsByIdAndOrganizationIdAndStatusIn(authenticated.getId(),
                    ORGANIZATION_ID, List.of(DeviceEnrollmentStatus.PENDING, DeviceEnrollmentStatus.AUTHENTICATED));
            inOrder.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(DEVICE_ID, ORGANIZATION_ID);
            inOrder.verify(deviceEnrollmentRepository).findByIdAndOrganizationId(authenticated.getId(),
                    ORGANIZATION_ID);
            verify(deviceEnrollmentRepository, times(1)).findByIdAndOrganizationId(authenticated.getId(),
                    ORGANIZATION_ID);
        }

        @Test
        @DisplayName("A TokenUpdate on an ACTIVE enrollment leaves the inventory to the daily run")
        void repeatedTokenUpdate_queuesNoInventory() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);

            // Act
            service.updateToken(principal(active), tokenUpdate(TOPIC, false));

            // Assert
            verifyNoInteractions(deviceInventoryService);
        }

        @Test
        @DisplayName("A TokenUpdate on an ACTIVE enrollment stores the new token and promotes nothing")
        void activeEnrollment_storesTokenOnly() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            active.setPushToken(null);

            // Act
            service.updateToken(principal(active), tokenUpdate(TOPIC, false));

            // Assert
            assertEquals(PUSH_TOKEN, active.getPushToken());
            verify(deviceEnrollmentRepository, never()).saveAndFlush(any());
            verify(deviceEnrollmentRepository, never()).findByDeviceIdAndOrganizationIdAndStatus(any(), any(), any());
            verifyNoInteractions(auditService);
        }

        @Test
        @DisplayName("A PENDING renewal of the ACTIVE enrollment is promoted and takes over its commands")
        void pendingRenewal_promotesAndTakesCommands() {
            // Arrange
            DeviceEnrollment renewed = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            renewed.setPushToken("token-of-the-renewed-enrollment");
            renewed.setBootstrapTokenEncrypted("escrowed-by-the-mac");
            DeviceEnrollment renewal = enrollment(DeviceEnrollmentStatus.PENDING, renewed.getId());
            activeEnrollmentIs(renewed);

            // Act
            service.updateToken(principal(renewal), tokenUpdate(TOPIC, false));

            // Assert
            assertEquals(DeviceDeactivationReason.RENEWED, renewed.getDeactivationReason());
            verify(deviceCommandRepository).moveRenewedCommands(eq(renewed.getId()), eq(renewal.getId()),
                    anyCollection(), eq(DeviceCommandStatus.EXPIRED), any());
            verify(deviceCommandRepository, never()).cancelOpenCommands(any(), anyCollection(), any(), any());
            assertEquals(DeviceEnrollmentStatus.ACTIVE, renewal.getStatus());
            assertEquals(PUSH_TOKEN, renewal.getPushToken());
            assertEquals("escrowed-by-the-mac", renewal.getBootstrapTokenEncrypted());
            verify(auditLogMapper).toRequest(eq(ORGANIZATION_ID), eq(null),
                    eq(DeviceCheckInConstant.AUDIT_ACTION_ENDED), eq(DeviceCheckInConstant.AUDIT_ENTITY_TYPE),
                    eq(renewed.getId()), any(), any());
        }

        @Test
        @DisplayName("A TokenUpdate naming a user answers 410 and stores no token")
        void userChannel_throwsGone() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);

            // Act and Assert
            assertThrows(GoneException.class, () -> service.updateToken(principal(active), tokenUpdate(TOPIC, true)));
            assertNull(active.getPushToken());
            verifyNoInteractions(deviceRepository);
        }

        @Test
        @DisplayName("A topic other than the connection's push topic answers 401")
        void otherTopic_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class,
                    () -> service.updateToken(principal(active), tokenUpdate("com.apple.mgmt.other", false)));
            assertNull(active.getPushToken());
            verifyNoInteractions(deviceRepository);
        }

        @Test
        @DisplayName("An enrollment that became INACTIVE meanwhile answers 401")
        void inactiveEnrollment_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment inactive = enrollment(DeviceEnrollmentStatus.INACTIVE, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class,
                    () -> service.updateToken(principal(inactive), tokenUpdate(TOPIC, false)));
            assertNull(inactive.getPushToken());
        }

        @Test
        @DisplayName("A TokenUpdate on a PENDING first enrollment answers 401")
        void pendingFirstEnrollment_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment pending = enrollment(DeviceEnrollmentStatus.PENDING, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class,
                    () -> service.updateToken(principal(pending), tokenUpdate(TOPIC, false)));
            assertEquals(DeviceEnrollmentStatus.PENDING, pending.getStatus());
            assertNull(pending.getPushToken());
        }

        @Test
        @DisplayName("A renewal whose renewed enrollment is no longer ACTIVE answers 401")
        void renewalOfEndedEnrollment_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment renewal = enrollment(DeviceEnrollmentStatus.PENDING, UUID.randomUUID());
            activeEnrollmentIs(null);

            // Act and Assert
            assertThrows(UnauthorizedException.class,
                    () -> service.updateToken(principal(renewal), tokenUpdate(TOPIC, false)));
            assertEquals(DeviceEnrollmentStatus.PENDING, renewal.getStatus());
        }
    }

    @Nested
    @DisplayName("checkOut")
    class CheckOut {

        @Test
        @DisplayName("Ends the ACTIVE enrollment, voids unpromoted ones, cancels commands, unenrolls the device "
                + "and finishes a retirement")
        void activeEnrollment_checksOut() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceEnrollment unpromoted = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatusIn(eq(DEVICE_ID),
                    eq(ORGANIZATION_ID), anyCollection())).thenReturn(List.of(unpromoted));

            // Act
            service.checkOut(principal(active), checkOut());

            // Assert
            assertEquals(DeviceEnrollmentStatus.INACTIVE, active.getStatus());
            assertEquals(DeviceDeactivationReason.CHECKED_OUT, active.getDeactivationReason());
            assertNotNull(active.getDeactivatedAt());
            assertEquals(DeviceDeactivationReason.VOIDED, unpromoted.getDeactivationReason());
            verify(deviceCommandRepository).cancelOpenCommands(eq(active.getId()), anyCollection(),
                    eq(DeviceCommandStatus.CANCELED), any());
            verify(deviceEnrollmentRequestRepository).expireOpenRequests(eq(ORGANIZATION_ID), eq(SERIAL),
                    any(Instant.class));
            assertEquals(DeviceStatus.UNENROLLED, device.getStatus());
            verify(deviceRetireService).finishRetirement(device, active.getId());
            verify(auditLogMapper).toRequest(eq(ORGANIZATION_ID), eq(null),
                    eq(DeviceCheckInConstant.AUDIT_ACTION_CHECKED_OUT), eq(DeviceCheckInConstant.AUDIT_ENTITY_TYPE),
                    eq(active.getId()), any(), any());
            verify(auditLogMapper).toRequest(eq(ORGANIZATION_ID), eq(null),
                    eq(DeviceCheckInConstant.AUDIT_ACTION_VOIDED), eq(DeviceCheckInConstant.AUDIT_ENTITY_TYPE),
                    eq(unpromoted.getId()), any(), any());
            verifyNoInteractions(appleConnectionQueryService);
        }

        @Test
        @DisplayName("A renewal is promoted with the renewed push values first, then checked out")
        void pendingRenewal_promotesThenChecksOut() {
            // Arrange
            DeviceEnrollment renewed = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            renewed.setPushToken(PUSH_TOKEN);
            DeviceEnrollment renewal = enrollment(DeviceEnrollmentStatus.PENDING, renewed.getId());
            activeEnrollmentIs(renewed);

            // Act
            service.checkOut(principal(renewal), checkOut());

            // Assert
            assertEquals(DeviceDeactivationReason.RENEWED, renewed.getDeactivationReason());
            verify(deviceCommandRepository).moveRenewedCommands(eq(renewed.getId()), eq(renewal.getId()),
                    anyCollection(), eq(DeviceCommandStatus.EXPIRED), any());
            assertEquals(PUSH_TOKEN, renewal.getPushToken());
            assertNotNull(renewal.getEnrolledAt());
            assertEquals(DeviceDeactivationReason.CHECKED_OUT, renewal.getDeactivationReason());
            assertEquals(DeviceStatus.UNENROLLED, device.getStatus());
        }

        @Test
        @DisplayName("A deleted device answers 401")
        void deletedDevice_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(DEVICE_ID, ORGANIZATION_ID))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> service.checkOut(principal(active), checkOut()));
            assertEquals(DeviceEnrollmentStatus.ACTIVE, active.getStatus());
        }

        @Test
        @DisplayName("A CheckOut after the acknowledged retirement answers 401 and changes nothing")
        void enrollmentEndedByRetirement_throwsUnauthorized() {
            // Arrange: the acknowledgement already ended the enrollment as REMOVED.
            DeviceEnrollment removed = enrollment(DeviceEnrollmentStatus.INACTIVE, null);
            removed.setDeactivationReason(DeviceDeactivationReason.REMOVED);

            // Act and Assert: the late CheckOut is refused and finishes nothing a second time.
            assertThrows(UnauthorizedException.class, () -> service.checkOut(principal(removed), checkOut()));
            assertEquals(DeviceDeactivationReason.REMOVED, removed.getDeactivationReason());
            verify(deviceRetireService, never()).finishRetirement(any(), any());
            verify(deviceCommandRepository, never()).cancelOpenCommands(any(), anyCollection(), any(), any());
        }

        @Test
        @DisplayName("CheckOut on an AUTHENTICATED first enrollment answers 401")
        void authenticatedFirstEnrollment_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment authenticated = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> service.checkOut(principal(authenticated), checkOut()));
            assertEquals(DeviceEnrollmentStatus.AUTHENTICATED, authenticated.getStatus());
            assertEquals(DeviceStatus.PENDING, device.getStatus());
        }
    }

    @Nested
    @DisplayName("answerDeclarativeManagement")
    class AnswerDeclarativeManagement {

        private final byte[] answer = "{\"SyncTokens\":{}}".getBytes();

        @Test
        @DisplayName("An ACTIVE enrollment gets its organization's answer and stays as it is")
        void activeEnrollment_returnsAnswer() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            when(deviceDeclarationQueryService.buildDeclarativeManagementAnswer(ORGANIZATION_ID, "tokens"))
                    .thenReturn(answer);

            // Act
            Optional<byte[]> body = service.answerDeclarativeManagement(principal(active),
                    declarativeManagement(false));

            // Assert
            assertEquals(answer, body.orElseThrow());
            assertEquals(DeviceEnrollmentStatus.ACTIVE, active.getStatus());
            assertNotNull(device.getLastCheckInAt());
            verify(deviceCommandRepository, never()).moveRenewedCommands(any(), any(), anyCollection(), any(),
                    any());
        }

        @Test
        @DisplayName("A renewal not promoted yet is promoted with the renewed push values, then answered")
        void pendingRenewal_promotesThenAnswers() {
            // Arrange
            DeviceEnrollment renewed = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            renewed.setPushToken(PUSH_TOKEN);
            DeviceEnrollment renewal = enrollment(DeviceEnrollmentStatus.PENDING, renewed.getId());
            activeEnrollmentIs(renewed);
            when(deviceDeclarationQueryService.buildDeclarativeManagementAnswer(ORGANIZATION_ID, "tokens"))
                    .thenReturn(answer);

            // Act
            Optional<byte[]> body = service.answerDeclarativeManagement(principal(renewal),
                    declarativeManagement(false));

            // Assert
            assertEquals(answer, body.orElseThrow());
            assertEquals(DeviceEnrollmentStatus.ACTIVE, renewal.getStatus());
            assertEquals(DeviceEnrollmentStatus.INACTIVE, renewed.getStatus());
            assertEquals(DeviceDeactivationReason.RENEWED, renewed.getDeactivationReason());
            assertEquals(PUSH_TOKEN, renewal.getPushToken());
            verify(deviceCommandRepository).moveRenewedCommands(eq(renewed.getId()), eq(renewal.getId()),
                    anyCollection(), eq(DeviceCommandStatus.EXPIRED), any());
        }

        @Test
        @DisplayName("A status report is stored under the signer's organization and device, with no answer body")
        void statusReport_isStoredWithoutBody() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            String report = "{\"StatusItems\":{}}";

            // Act
            Optional<byte[]> body = service.answerDeclarativeManagement(principal(active),
                    declarativeManagement(false, "status", report));

            // Assert
            assertTrue(body.isEmpty());
            verify(deviceDeclarationStatusService).saveStatusReport(ORGANIZATION_ID, DEVICE_ID, report);
            verifyNoInteractions(deviceDeclarationQueryService);
            assertNotNull(device.getLastCheckInAt());
        }

        @Test
        @DisplayName("A request for one declaration is answered with that declaration of the signer's organization")
        void declarationEndpoint_returnsDeclaration() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            String endpoint = "declaration/configuration/com.example.update";
            when(deviceDeclarationQueryService.buildDeclarationAnswer(ORGANIZATION_ID, endpoint)).thenReturn(answer);

            // Act
            Optional<byte[]> body = service.answerDeclarativeManagement(principal(active),
                    declarativeManagement(false, endpoint, null));

            // Assert
            assertEquals(answer, body.orElseThrow());
            verify(deviceDeclarationQueryService, never()).buildDeclarativeManagementAnswer(any(), any());
            verifyNoInteractions(deviceDeclarationStatusService);
        }

        @Test
        @DisplayName("A status report of a Mac without a managed enrollment answers 401 and stores nothing")
        void statusReportOfAuthenticatedEnrollment_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment authenticated = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> service.answerDeclarativeManagement(
                    principal(authenticated), declarativeManagement(false, "status", "{}")));
            verifyNoInteractions(deviceDeclarationStatusService);
        }

        @Test
        @DisplayName("An AUTHENTICATED first enrollment answers 401 and sees no declaration")
        void authenticatedFirstEnrollment_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment authenticated = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class,
                    () -> service.answerDeclarativeManagement(principal(authenticated), declarativeManagement(false)));
            assertEquals(DeviceEnrollmentStatus.AUTHENTICATED, authenticated.getStatus());
            verifyNoInteractions(deviceDeclarationQueryService);
        }

        @Test
        @DisplayName("A declarative management request of a user channel answers 410")
        void userChannel_throwsGone() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);

            // Act and Assert
            assertThrows(GoneException.class,
                    () -> service.answerDeclarativeManagement(principal(active), declarativeManagement(true)));
            verifyNoInteractions(deviceDeclarationQueryService);
        }
    }

    private DeviceCommand command(DeviceEnrollment owner, DeviceCommandStatus status, Instant sentAt) {
        DeviceCommand command = DeviceCommand.builder()
                .organizationId(ORGANIZATION_ID)
                .deviceId(DEVICE_ID)
                .enrollmentId(owner.getId())
                .commandUuid(UUID.randomUUID())
                .requestType(DeviceCommandRequestType.DEVICE_INFORMATION)
                .payloadPlistEncrypted("encrypted-command")
                .status(status)
                .sentAt(sentAt)
                .build();
        when(deviceCommandRepository.findByCommandUuidAndEnrollmentIdAndOrganizationId(command.getCommandUuid(),
                owner.getId(), ORGANIZATION_ID)).thenReturn(Optional.of(command));
        return command;
    }

    private void nextCommandIs(DeviceEnrollment owner, DeviceCommand next) {
        when(deviceCommandRepository.findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(
                eq(owner.getId()), eq(ORGANIZATION_ID), anyCollection())).thenReturn(Optional.ofNullable(next));
    }

    /** The commands the queue hands out in turn, as it would once each ended one leaves the statuses asked for. */
    private void nextCommandsAre(DeviceEnrollment owner, DeviceCommand first, DeviceCommand second) {
        when(deviceCommandRepository.findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(
                eq(owner.getId()), eq(ORGANIZATION_ID), anyCollection()))
                .thenReturn(Optional.of(first), Optional.of(second));
    }

    private void commandBodyIs(DeviceCommand command, String commandPlist, byte[] body) {
        when(appleMdmPlistHelper.writeCommand(new DeviceCommandDelivery(command.getCommandUuid(),
                command.getRequestType(), commandPlist, null))).thenReturn(Optional.ofNullable(body));
    }

    private static DeviceConnectMessage report(DeviceConnectStatus status, DeviceCommand command) {
        return new DeviceConnectMessage(status, command.getCommandUuid(), "<plist>result</plist>",
                "<plist>chain</plist>");
    }

    private static DeviceConnectMessage idle() {
        return new DeviceConnectMessage(DeviceConnectStatus.IDLE, null, null, null);
    }

    @Nested
    @DisplayName("connect")
    class Connect {

        @Test
        @DisplayName("An acknowledged DeviceInformation answer is stored as the device's inventory")
        void acknowledgedDeviceInformation_recordsInventory() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            nextCommandIs(active, null);
            DeviceInformationReport reported = new DeviceInformationReport(SERIAL, UDID, "Mac14,2", "15.2",
                    "24C101", "Test Mac");
            when(appleMdmPlistHelper.readDeviceInformation("<plist>result</plist>")).thenReturn(reported);

            // Act
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, sent));

            // Assert
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, sent.getStatus());
            verify(deviceInventoryService).recordDeviceInformation(ORGANIZATION_ID, DEVICE_ID, reported);
            verify(deviceInventoryService, never()).recordSecurityInfo(any(), any(), any());
        }

        @Test
        @DisplayName("An acknowledged SecurityInfo answer is stored as the device's inventory")
        void acknowledgedSecurityInfo_recordsInventory() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            sent.setRequestType(DeviceCommandRequestType.SECURITY_INFO);
            nextCommandIs(active, null);
            DeviceSecurityReport reported = new DeviceSecurityReport(Map.of("FDE_Enabled", true), null);
            when(appleMdmPlistHelper.readSecurityInfo("<plist>result</plist>")).thenReturn(reported);

            // Act
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, sent));

            // Assert
            verify(deviceInventoryService).recordSecurityInfo(ORGANIZATION_ID, DEVICE_ID, reported);
            verify(deviceInventoryService, never()).recordDeviceInformation(any(), any(), any());
        }

        @Test
        @DisplayName("An acknowledged InstalledApplicationList replaces the device's installed apps")
        void acknowledgedInstalledApplicationList_recordsApps() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            sent.setRequestType(DeviceCommandRequestType.INSTALLED_APPLICATION_LIST);
            nextCommandIs(active, null);
            List<DeviceInstalledAppReport> listed =
                    List.of(new DeviceInstalledAppReport("com.apple.Safari", "Safari", "18.2"));
            when(appleMdmPlistHelper.readInstalledApplications("<plist>result</plist>")).thenReturn(listed);

            // Act
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, sent));

            // Assert
            verify(deviceInventoryService).recordInstalledApplications(ORGANIZATION_ID, DEVICE_ID, listed);
            verify(deviceInventoryService, never()).recordSecurityInfo(any(), any(), any());
        }

        @Test
        @DisplayName("An acknowledged ProfileList stores the identifiers of the profiles the Mac listed")
        void acknowledgedProfileList_recordsProfileIdentifiers() {
            // Arrange: a ProfileList was sent to the Mac, and its answer lists one profile.
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            sent.setRequestType(DeviceCommandRequestType.PROFILE_LIST);
            nextCommandIs(active, null);
            List<String> listedProfiles = List.of("com.example.firewall");
            when(appleMdmPlistHelper.readProfileList("<plist>result</plist>")).thenReturn(listedProfiles);

            // Act: the Mac acknowledges the ProfileList.
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, sent));

            // Assert: the identifiers go to the device's inventory, and no other answer is stored.
            verify(deviceInventoryService).recordProfileList(ORGANIZATION_ID, DEVICE_ID, listedProfiles);
            verify(deviceInventoryService, never()).recordInstalledApplications(any(), any(), any());
        }

        @Test
        @DisplayName("An acknowledged ProfileList hands the listed profiles to the baseline delivery")
        void acknowledgedProfileList_deliversMissingBaselineProfiles() {
            // Arrange: a ProfileList was sent to the Mac, and its answer lists one profile.
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            sent.setRequestType(DeviceCommandRequestType.PROFILE_LIST);
            nextCommandIs(active, null);
            List<String> listedProfiles = List.of("com.example.firewall");
            when(appleMdmPlistHelper.readProfileList("<plist>result</plist>")).thenReturn(listedProfiles);

            // Act: the Mac acknowledges the ProfileList.
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, sent));

            // Assert: the baseline delivery queues what the listed profiles lack on this enrollment.
            verify(deviceBaselineDeliveryService).deliverMissingProfiles(ORGANIZATION_ID, DEVICE_ID, active.getId(),
                    listedProfiles);
        }

        @Test
        @DisplayName("An acknowledged ProfileList hands the listed profiles to the WARP profile delivery")
        void acknowledgedProfileList_deliversWarpProfile() {
            // Arrange: a ProfileList was sent to the Mac, and its answer lists one profile.
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            sent.setRequestType(DeviceCommandRequestType.PROFILE_LIST);
            nextCommandIs(active, null);
            List<String> listedProfiles = List.of("com.example.firewall");
            when(appleMdmPlistHelper.readProfileList("<plist>result</plist>")).thenReturn(listedProfiles);

            // Act: the Mac acknowledges the ProfileList.
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, sent));

            // Assert: the WARP delivery decides on this enrollment whether the Mac needs the profile.
            verify(deviceWarpProfileService).deliverWarpProfile(ORGANIZATION_ID, DEVICE_ID, active.getId(),
                    listedProfiles);
        }

        @Test
        @DisplayName("An acknowledged ProfileList takes the baseline lock, while a profile is missing, before the "
                + "device-row lock")
        void acknowledgedProfileList_locksBaselineBeforeDeviceRow() {
            // Arrange: a ProfileList was sent to the Mac.
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            sent.setRequestType(DeviceCommandRequestType.PROFILE_LIST);
            when(deviceCommandRepository.existsByCommandUuidAndOrganizationIdAndRequestType(sent.getCommandUuid(),
                    ORGANIZATION_ID, DeviceCommandRequestType.PROFILE_LIST)).thenReturn(true);
            nextCommandIs(active, null);
            List<String> listedProfiles = List.of("com.example.firewall");
            when(appleMdmPlistHelper.readProfileList("<plist>result</plist>")).thenReturn(listedProfiles);

            // Act
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, sent));

            // Assert: the profiles are stored under the baseline lock, taken in the order a baseline change takes it.
            InOrder inOrder = inOrder(deviceBaselineDeliveryService, deviceRepository);
            inOrder.verify(deviceBaselineDeliveryService).lockBaselineWhileProfilesMissing(ORGANIZATION_ID);
            inOrder.verify(deviceRepository).findByIdAndOrganizationIdForUpdate(DEVICE_ID, ORGANIZATION_ID);
            inOrder.verify(deviceBaselineDeliveryService).deliverMissingProfiles(ORGANIZATION_ID, DEVICE_ID,
                    active.getId(), listedProfiles);
        }

        @Test
        @DisplayName("An answer to another command takes no baseline lock")
        void acknowledgedDeviceInformation_takesNoBaselineLock() {
            // Arrange: a DeviceInformation was sent to the Mac.
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            nextCommandIs(active, null);

            // Act
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, sent));

            // Assert
            verify(deviceBaselineDeliveryService, never()).lockBaselineWhileProfilesMissing(any());
        }

        @Test
        @DisplayName("A ProfileList that ends in Error delivers no baseline profile")
        void failedProfileList_deliversNothing() {
            // Arrange: a ProfileList was sent to the Mac.
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            sent.setRequestType(DeviceCommandRequestType.PROFILE_LIST);
            nextCommandIs(active, null);

            // Act: the Mac reports an error, so it listed nothing.
            service.connect(principal(active), report(DeviceConnectStatus.ERROR, sent));

            // Assert
            verifyNoInteractions(deviceBaselineDeliveryService);
        }

        @Test
        @DisplayName("An inventory command that ends in Error stores no inventory")
        void failedDeviceInformation_recordsNoInventory() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            nextCommandIs(active, null);

            // Act
            service.connect(principal(active), report(DeviceConnectStatus.ERROR, sent));

            // Assert
            assertEquals(DeviceCommandStatus.ERROR, sent.getStatus());
            verifyNoInteractions(deviceInventoryService);
        }

        @Test
        @DisplayName("An acknowledged FileVault key rotation escrows the new key the Mac returned")
        void acknowledgedRotation_escrowsTheNewKey() {
            // Arrange: a rotation was sent, and the Mac answers with the new key encrypted to the escrow.
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            sent.setRequestType(DeviceCommandRequestType.ROTATE_FILEVAULT_KEY);
            nextCommandIs(active, null);
            when(appleMdmPlistHelper.readRotatedRecoveryKey("<plist>result</plist>"))
                    .thenReturn(Optional.of("rotated-cms-that-must-never-be-printed"));

            // Act: the Mac reports the rotation as done.
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, sent));

            // Assert: the new key goes to the escrow, which makes it the device's current key.
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, sent.getStatus());
            verify(deviceFileVaultKeyService).escrow(ORGANIZATION_ID, DEVICE_ID,
                    "rotated-cms-that-must-never-be-printed");
        }

        @Test
        @DisplayName("An acknowledged rotation without a new key escrows nothing and keeps the replaced key")
        void acknowledgedRotationWithoutKey_escrowsNothing() {
            // Arrange: the Mac acknowledges the rotation but returns no new key.
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            sent.setRequestType(DeviceCommandRequestType.ROTATE_FILEVAULT_KEY);
            nextCommandIs(active, null);
            when(appleMdmPlistHelper.readRotatedRecoveryKey("<plist>result</plist>")).thenReturn(Optional.empty());

            // Act: the Mac reports the rotation as done.
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, sent));

            // Assert: the command is acknowledged and the escrow is left as it is.
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, sent.getStatus());
            verifyNoInteractions(deviceFileVaultKeyService);
        }

        @Test
        @DisplayName("A rotation that ends in Error reads no key and escrows nothing")
        void failedRotation_escrowsNothing() {
            // Arrange: a rotation was sent.
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            sent.setRequestType(DeviceCommandRequestType.ROTATE_FILEVAULT_KEY);
            nextCommandIs(active, null);

            // Act: the Mac reports that the rotation failed.
            service.connect(principal(active), report(DeviceConnectStatus.ERROR, sent));

            // Assert: the old key stays the current one.
            assertEquals(DeviceCommandStatus.ERROR, sent.getStatus());
            verify(appleMdmPlistHelper, never()).readRotatedRecoveryKey(any());
            verifyNoInteractions(deviceFileVaultKeyService);
        }

        @Test
        @DisplayName("An acknowledged command of another kind escrows no key")
        void acknowledgedOtherCommand_escrowsNothing() {
            // Arrange: a DeviceInformation was sent.
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            nextCommandIs(active, null);

            // Act: the Mac answers it.
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, sent));

            // Assert: no rotation answer is read and the escrow is left as it is.
            verify(appleMdmPlistHelper, never()).readRotatedRecoveryKey(any());
            verifyNoInteractions(deviceFileVaultKeyService);
        }

        @Test
        @DisplayName("Idle hands out the oldest waiting command, decrypted, and marks it SENT")
        void idleWithWaitingCommand_marksSentAndReturnsCommand() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand queued = command(active, DeviceCommandStatus.QUEUED, null);
            nextCommandIs(active, queued);
            when(aesEncryptionService.decrypt("encrypted-command")).thenReturn("<plist>command</plist>");
            byte[] body = {1, 2, 3};
            commandBodyIs(queued, "<plist>command</plist>", body);

            // Act
            Optional<byte[]> delivery = service.connect(principal(active), idle());

            // Assert
            assertTrue(delivery.isPresent());
            assertEquals(body, delivery.get());
            assertEquals(DeviceCommandStatus.SENT, queued.getStatus());
            assertNotNull(queued.getSentAt());
            assertNotNull(device.getLastCheckInAt());
            verify(deviceCommandRepository).findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(
                    active.getId(), ORGANIZATION_ID, List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.SENT,
                            DeviceCommandStatus.NOT_NOW));
        }

        @Test
        @DisplayName("Idle with no waiting command hands out nothing")
        void idleWithoutCommand_returnsEmpty() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            nextCommandIs(active, null);

            // Act
            Optional<byte[]> delivery = service.connect(principal(active), idle());

            // Assert
            assertFalse(delivery.isPresent());
        }

        @Test
        @DisplayName("Acknowledged stores the result encrypted and completes the command")
        void acknowledged_storesEncryptedResult() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            nextCommandIs(active, null);
            when(aesEncryptionService.encrypt("<plist>result</plist>")).thenReturn("encrypted-result");

            // Act
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, sent));

            // Assert
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, sent.getStatus());
            assertEquals("encrypted-result", sent.getResultPlistEncrypted());
            assertNotNull(sent.getCompletedAt());
            // The answered command is handed on, so a profile command records where its profile stands.
            verify(deviceProfileService).recordCommandResult(sent);
        }

        @Test
        @DisplayName("After Acknowledged or Error the declined commands wait for the Mac's next Idle")
        void reportOtherThanIdle_leavesDeclinedCommandsOut() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand acknowledged = command(active, DeviceCommandStatus.SENT, Instant.now());
            DeviceCommand failed = command(active, DeviceCommandStatus.SENT, Instant.now());
            nextCommandIs(active, null);

            // Act
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, acknowledged));
            service.connect(principal(active), report(DeviceConnectStatus.ERROR, failed));

            // Assert
            verify(deviceCommandRepository, times(2))
                    .findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(active.getId(),
                            ORGANIZATION_ID, List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.SENT));
        }

        @Test
        @DisplayName("A lock's PIN, stored apart from its payload, is decrypted and handed to the command body")
        void lockWithStoredPin_deliversPinBesidePayload() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand lock = command(active, DeviceCommandStatus.QUEUED, null);
            lock.setRequestType(DeviceCommandRequestType.DEVICE_LOCK);
            lock.setLockPinEncrypted("encrypted-pin");
            nextCommandIs(active, lock);
            when(aesEncryptionService.decrypt("encrypted-command")).thenReturn("<plist>lock</plist>");
            when(aesEncryptionService.decrypt("encrypted-pin")).thenReturn("482913");
            byte[] body = {4, 2};
            when(appleMdmPlistHelper.writeCommand(new DeviceCommandDelivery(lock.getCommandUuid(),
                    DeviceCommandRequestType.DEVICE_LOCK, "<plist>lock</plist>", "482913")))
                    .thenReturn(Optional.of(body));

            // Act
            Optional<byte[]> delivery = service.connect(principal(active), idle());

            // Assert
            assertEquals(body, delivery.orElseThrow());
            assertEquals(DeviceCommandStatus.SENT, lock.getStatus());
        }

        @Test
        @DisplayName("A payload that cannot be decrypted ends its command, the next one is sent and the report is kept")
        void undecryptablePayload_endsCommandAndSendsNext() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand reported = command(active, DeviceCommandStatus.SENT, Instant.now());
            DeviceCommand broken = command(active, DeviceCommandStatus.QUEUED, null);
            broken.setPayloadPlistEncrypted("encrypted-with-a-lost-key");
            DeviceCommand next = command(active, DeviceCommandStatus.QUEUED, null);
            nextCommandsAre(active, broken, next);
            when(aesEncryptionService.encrypt("<plist>result</plist>")).thenReturn("encrypted-result");
            RuntimeException failure = new RuntimeException("Failed to decrypt data");
            when(aesEncryptionService.decrypt("encrypted-with-a-lost-key")).thenThrow(failure);
            when(aesEncryptionService.decrypt("encrypted-command")).thenReturn("<plist>command</plist>");
            byte[] body = {7, 8};
            commandBodyIs(next, "<plist>command</plist>", body);

            // Act
            Optional<byte[]> delivery =
                    service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, reported));

            // Assert
            assertEquals(body, delivery.orElseThrow());
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, reported.getStatus());
            assertEquals("encrypted-result", reported.getResultPlistEncrypted());
            assertEquals(DeviceCommandStatus.COMMAND_FORMAT_ERROR, broken.getStatus());
            assertNotNull(broken.getCompletedAt());
            assertNull(broken.getSentAt());
            assertNull(broken.getErrorChain());
            assertEquals(DeviceCommandStatus.SENT, next.getStatus());
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(DeviceCheckInServiceLogConstant.COMMAND_PAYLOAD_UNDECRYPTABLE), eq(failure),
                    eq(broken.getCommandUuid()));
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(DeviceCheckInServiceLogConstant.COMMAND_PAYLOAD_UNREADABLE), eq(broken.getCommandUuid()),
                    eq(broken.getRequestType()), eq(active.getId()));
        }

        @Test
        @DisplayName("A lock whose payload decrypts and whose PIN does not is ended and never sent, and the next "
                + "command is sent")
        void undecryptableLockPin_endsCommandAndSendsNext() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand lock = command(active, DeviceCommandStatus.QUEUED, null);
            lock.setRequestType(DeviceCommandRequestType.DEVICE_LOCK);
            lock.setLockPinEncrypted("encrypted-pin-with-a-lost-key");
            DeviceCommand next = command(active, DeviceCommandStatus.QUEUED, null);
            nextCommandsAre(active, lock, next);
            RuntimeException failure = new RuntimeException("Failed to decrypt data");
            when(aesEncryptionService.decrypt("encrypted-pin-with-a-lost-key")).thenThrow(failure);
            when(aesEncryptionService.decrypt("encrypted-command")).thenReturn("<plist>command</plist>");
            byte[] body = {5, 6};
            commandBodyIs(next, "<plist>command</plist>", body);

            // Act
            Optional<byte[]> delivery = service.connect(principal(active), idle());

            // Assert
            assertEquals(body, delivery.orElseThrow());
            assertEquals(DeviceCommandStatus.COMMAND_FORMAT_ERROR, lock.getStatus());
            assertNotNull(lock.getCompletedAt());
            assertNull(lock.getSentAt());
            assertEquals(DeviceCommandStatus.SENT, next.getStatus());
            // Only the next command's body is written, so the lock never reached the Mac without its PIN.
            verify(appleMdmPlistHelper, times(1)).writeCommand(any(DeviceCommandDelivery.class));
            verify(appleMdmPlistHelper).writeCommand(new DeviceCommandDelivery(next.getCommandUuid(),
                    next.getRequestType(), "<plist>command</plist>", null));
            verify(loggingService).error(any(LogPrefix.class), eq(LogLayer.SERVICE),
                    eq(DeviceCheckInServiceLogConstant.COMMAND_PAYLOAD_UNDECRYPTABLE), eq(failure),
                    eq(lock.getCommandUuid()));
        }

        @Test
        @DisplayName("A payload that is no Command dictionary ends its command and the next one is sent")
        void unreadablePayload_endsCommandAndSendsNext() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand broken = command(active, DeviceCommandStatus.SENT, Instant.now().minusSeconds(60));
            DeviceCommand next = command(active, DeviceCommandStatus.QUEUED, null);
            nextCommandsAre(active, broken, next);
            when(aesEncryptionService.decrypt("encrypted-command")).thenReturn("<plist>command</plist>");
            byte[] body = {9};
            when(appleMdmPlistHelper.writeCommand(any(DeviceCommandDelivery.class))).thenReturn(Optional.empty(),
                    Optional.of(body));

            // Act
            Optional<byte[]> delivery = service.connect(principal(active), idle());

            // Assert
            assertEquals(body, delivery.orElseThrow());
            assertEquals(DeviceCommandStatus.COMMAND_FORMAT_ERROR, broken.getStatus());
            assertNotNull(broken.getCompletedAt());
            assertEquals(DeviceCommandStatus.SENT, next.getStatus());
        }

        @Test
        @DisplayName("When every waiting payload is unreadable the commands end and nothing is handed out")
        void onlyUnreadablePayloads_returnsEmpty() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand broken = command(active, DeviceCommandStatus.QUEUED, null);
            broken.setPayloadPlistEncrypted(null);
            when(deviceCommandRepository.findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(
                    eq(active.getId()), eq(ORGANIZATION_ID), anyCollection()))
                    .thenReturn(Optional.of(broken), Optional.empty());

            // Act
            Optional<byte[]> delivery = service.connect(principal(active), idle());

            // Assert
            assertFalse(delivery.isPresent());
            assertEquals(DeviceCommandStatus.COMMAND_FORMAT_ERROR, broken.getStatus());
            verifyNoInteractions(appleMdmPlistHelper);
        }

        @Test
        @DisplayName("An unreadable profile command is ended and handed to the profile domain, so its row does "
                + "not stay pending")
        void unreadableProfileCommand_handsEndedCommandToProfileService() {
            // Arrange: an install waits in the queue, but its stored payload cannot be decrypted.
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand install = command(active, DeviceCommandStatus.QUEUED, null);
            install.setRequestType(DeviceCommandRequestType.INSTALL_PROFILE);
            install.setPayloadPlistEncrypted("encrypted-with-a-lost-key");
            when(deviceCommandRepository.findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(
                    eq(active.getId()), eq(ORGANIZATION_ID), anyCollection()))
                    .thenReturn(Optional.of(install), Optional.empty());
            when(aesEncryptionService.decrypt("encrypted-with-a-lost-key"))
                    .thenThrow(new RuntimeException("Failed to decrypt data"));

            // Act: the Mac connects and asks for its next command.
            Optional<byte[]> delivery = service.connect(principal(active), idle());

            // Assert: nothing is delivered and the command is ended.
            assertFalse(delivery.isPresent());
            assertEquals(DeviceCommandStatus.COMMAND_FORMAT_ERROR, install.getStatus());
            assertNotNull(install.getCompletedAt());
            // No answer from the Mac follows, so the ended command reaches the profile domain at once.
            verify(deviceProfileService).recordCommandResult(install);
            verifyNoInteractions(appleMdmPlistHelper);
        }

        @Test
        @DisplayName("Error stores the ErrorChain and completes the command")
        void error_storesErrorChain() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            nextCommandIs(active, null);

            // Act
            service.connect(principal(active), report(DeviceConnectStatus.ERROR, sent));

            // Assert
            assertEquals(DeviceCommandStatus.ERROR, sent.getStatus());
            assertEquals("<plist>chain</plist>", sent.getErrorChain());
            assertNull(sent.getResultPlistEncrypted());
            assertNotNull(sent.getCompletedAt());
        }

        @Test
        @DisplayName("NotNow keeps the command open and leaves the declined commands out of the next choice")
        void notNow_keepsCommandOpenAndSkipsDeclined() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand sent = command(active, DeviceCommandStatus.SENT, Instant.now());
            nextCommandIs(active, null);

            // Act
            service.connect(principal(active), report(DeviceConnectStatus.NOT_NOW, sent));

            // Assert
            assertEquals(DeviceCommandStatus.NOT_NOW, sent.getStatus());
            assertNull(sent.getCompletedAt());
            verify(deviceCommandRepository).findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(
                    active.getId(), ORGANIZATION_ID, List.of(DeviceCommandStatus.QUEUED, DeviceCommandStatus.SENT));
        }

        @Test
        @DisplayName("An acknowledgement of a command that expired after it was sent is still recorded")
        void acknowledgedExpiredSentCommand_isRecorded() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand expired = command(active, DeviceCommandStatus.EXPIRED, Instant.now());
            nextCommandIs(active, null);

            // Act
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, expired));

            // Assert
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, expired.getStatus());
        }

        @Test
        @DisplayName("A report on a CommandUUID the enrollment does not have answers 401 and hands out nothing")
        void unknownCommand_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceConnectMessage message = new DeviceConnectMessage(DeviceConnectStatus.ACKNOWLEDGED,
                    UUID.randomUUID(), "<plist>result</plist>", null);

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> service.connect(principal(active), message));
            verify(deviceCommandRepository, never())
                    .findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(any(), any(),
                            anyCollection());
            verifyNoInteractions(aesEncryptionService);
        }

        @Test
        @DisplayName("A replayed report on a command already answered answers 401 and keeps its answer")
        void answeredCommand_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand acknowledged = command(active, DeviceCommandStatus.ACKNOWLEDGED, Instant.now());

            // Act and Assert
            assertThrows(UnauthorizedException.class,
                    () -> service.connect(principal(active), report(DeviceConnectStatus.ERROR, acknowledged)));
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, acknowledged.getStatus());
            assertNull(acknowledged.getErrorChain());
        }

        @Test
        @DisplayName("A renewal's first connect promotes it, moves the open commands and then hands them out")
        void pendingRenewal_promotesThenHandsOutCommand() {
            // Arrange
            DeviceEnrollment renewed = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            renewed.setPushToken(PUSH_TOKEN);
            DeviceEnrollment renewal = enrollment(DeviceEnrollmentStatus.PENDING, renewed.getId());
            activeEnrollmentIs(renewed);
            nextCommandIs(renewal, null);

            // Act
            service.connect(principal(renewal), idle());

            // Assert
            assertEquals(DeviceEnrollmentStatus.ACTIVE, renewal.getStatus());
            assertEquals(DeviceDeactivationReason.RENEWED, renewed.getDeactivationReason());
            assertEquals(PUSH_TOKEN, renewal.getPushToken());
            verify(deviceCommandRepository).moveRenewedCommands(eq(renewed.getId()), eq(renewal.getId()),
                    anyCollection(), eq(DeviceCommandStatus.EXPIRED), any());
            verify(deviceCommandRepository).findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(
                    eq(renewal.getId()), eq(ORGANIZATION_ID), anyCollection());
        }

        @Test
        @DisplayName("A first enrollment that is not ACTIVE yet answers 401")
        void authenticatedFirstEnrollment_throwsUnauthorized() {
            // Arrange
            DeviceEnrollment authenticated = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);

            // Act and Assert
            assertThrows(UnauthorizedException.class, () -> service.connect(principal(authenticated), idle()));
            verify(deviceCommandRepository, never())
                    .findFirstByEnrollmentIdAndOrganizationIdAndStatusInOrderByCreatedAtAscIdAsc(any(), any(),
                            anyCollection());
        }

        @Test
        @DisplayName("An acknowledged retirement removal ends the enrollment as REMOVED and finishes the retirement")
        void acknowledgedRetirementRemoval_endsManagement() {
            // Arrange: the Mac was sent its retirement's RemoveProfile, and has an unpromoted renewal.
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceEnrollment unpromoted = enrollment(DeviceEnrollmentStatus.PENDING, null);
            DeviceCommand removal = retirementRemoval(active);
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatusIn(eq(DEVICE_ID),
                    eq(ORGANIZATION_ID), anyCollection())).thenReturn(List.of(unpromoted));
            nextCommandIs(active, null);

            // Act: the Mac acknowledges the removal.
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, removal));

            // Assert: management ends as on a CheckOut, as REMOVED, and the retirement is finished.
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, removal.getStatus());
            assertEquals(DeviceEnrollmentStatus.INACTIVE, active.getStatus());
            assertEquals(DeviceDeactivationReason.REMOVED, active.getDeactivationReason());
            assertNotNull(active.getDeactivatedAt());
            assertEquals(DeviceDeactivationReason.VOIDED, unpromoted.getDeactivationReason());
            verify(deviceCommandRepository).cancelOpenCommands(eq(active.getId()), anyCollection(),
                    eq(DeviceCommandStatus.CANCELED), any());
            verify(deviceEnrollmentRequestRepository).expireOpenRequests(eq(ORGANIZATION_ID), eq(SERIAL),
                    any(Instant.class));
            assertEquals(DeviceStatus.UNENROLLED, device.getStatus());
            verify(deviceRetireService).finishRetirement(device, active.getId());
            verify(auditLogMapper).toRequest(eq(ORGANIZATION_ID), eq(null),
                    eq(DeviceCheckInConstant.AUDIT_ACTION_REMOVED), eq(DeviceCheckInConstant.AUDIT_ENTITY_TYPE),
                    eq(active.getId()), any(), any());
        }

        @Test
        @DisplayName("An error answer to a retirement removal leaves the Mac managed")
        void failedRetirementRemoval_keepsManagement() {
            // Arrange: the Mac was sent its retirement's RemoveProfile.
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand removal = retirementRemoval(active);
            nextCommandIs(active, null);

            // Act: the Mac answers with an error.
            service.connect(principal(active), report(DeviceConnectStatus.ERROR, removal));

            // Assert: the error is stored and nothing of the management ends.
            assertEquals(DeviceCommandStatus.ERROR, removal.getStatus());
            assertEquals(DeviceEnrollmentStatus.ACTIVE, active.getStatus());
            assertEquals(DeviceStatus.PENDING, device.getStatus());
            verify(deviceCommandRepository, never()).cancelOpenCommands(any(), anyCollection(), any(), any());
            verify(deviceRetireService, never()).finishRetirement(any(), any());
        }

        @Test
        @DisplayName("An acknowledged removal of a baseline profile leaves the Mac managed")
        void acknowledgedBaselineRemoval_keepsManagement() {
            // Arrange: a RemoveProfile without a deadline, as the baseline sends it.
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCommand removal = retirementRemoval(active);
            removal.setDeadlineAt(null);
            nextCommandIs(active, null);

            // Act: the Mac acknowledges the removal.
            service.connect(principal(active), report(DeviceConnectStatus.ACKNOWLEDGED, removal));

            // Assert: the answer is stored and the enrollment stays ACTIVE.
            assertEquals(DeviceCommandStatus.ACKNOWLEDGED, removal.getStatus());
            assertEquals(DeviceEnrollmentStatus.ACTIVE, active.getStatus());
            verify(deviceRetireService, never()).finishRetirement(any(), any());
        }
    }

    /** A SENT RemoveProfile of the enrollment profile with a deadline, as a retirement queues it. */
    private DeviceCommand retirementRemoval(DeviceEnrollment owner) {
        DeviceCommand removal = command(owner, DeviceCommandStatus.SENT, Instant.now());
        removal.setRequestType(DeviceCommandRequestType.REMOVE_PROFILE);
        removal.setProfileIdentifier("com.korur.ulak.enrollment");
        removal.setDeadlineAt(Instant.now().plusSeconds(604800));
        return removal;
    }
}
