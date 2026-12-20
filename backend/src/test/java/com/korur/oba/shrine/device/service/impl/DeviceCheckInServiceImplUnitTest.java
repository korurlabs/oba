package com.korur.oba.shrine.device.service.impl;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.security.cert.X509Certificate;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleMdmConnection;
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.connect.apple.service.AppleConnectionQueryService;
import com.korur.oba.dojo.audit.mapper.AuditLogMapper;
import com.korur.oba.dojo.audit.service.AuditService;
import com.korur.oba.dojo.exception.internal.auth.UnauthorizedException;
import com.korur.oba.dojo.exception.internal.business.GoneException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceCheckInConstant;
import com.korur.oba.shrine.device.dto.DeviceCheckInMessage;
import com.korur.oba.shrine.device.entity.Device;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.enums.DeviceCheckInMessageType;
import com.korur.oba.shrine.device.enums.DeviceCommandStatus;
import com.korur.oba.shrine.device.enums.DeviceDeactivationReason;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.enums.DeviceStatus;
import com.korur.oba.shrine.device.mapper.DeviceEnrollmentMapper;
import com.korur.oba.shrine.device.repository.DeviceCommandRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRepository;
import com.korur.oba.shrine.device.repository.DeviceEnrollmentRequestRepository;
import com.korur.oba.shrine.device.repository.DeviceRepository;
import com.korur.oba.shrine.device.validator.DeviceCheckInValidator;

/**
 * Unit tests of the enrollment state machine of a Mac's check-in.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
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
                loggingService);
        device = Device.builder().organizationId(ORGANIZATION_ID).serialNumber(SERIAL).build();
        device.setId(DEVICE_ID);
        when(deviceRepository.findByIdAndOrganizationIdForUpdate(DEVICE_ID, ORGANIZATION_ID))
                .thenReturn(Optional.of(device));
        when(appleConnectionQueryService.findMdmConnection(CONNECTION_ID)).thenReturn(
                Optional.of(new AppleMdmConnection(CONNECTION_ID, ORGANIZATION_ID, deviceCaCertificate, TOPIC)));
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

    private void activeEnrollmentIs(DeviceEnrollment active) {
        when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatus(DEVICE_ID, ORGANIZATION_ID,
                DeviceEnrollmentStatus.ACTIVE)).thenReturn(Optional.ofNullable(active));
    }

    private static UlakDevicePrincipal principal(DeviceEnrollment enrollment) {
        return new UlakDevicePrincipal(ORGANIZATION_ID, CONNECTION_ID, DEVICE_ID, enrollment.getId());
    }

    private static DeviceCheckInMessage authenticate(String serialNumber, String udid) {
        return new DeviceCheckInMessage(DeviceCheckInMessageType.AUTHENTICATE, TOPIC, serialNumber, udid,
                "Mac14,2", "15.2", "24C101", "Test Mac", null, null, false, false);
    }

    private static DeviceCheckInMessage tokenUpdate(String topic, boolean userChannel) {
        return new DeviceCheckInMessage(DeviceCheckInMessageType.TOKEN_UPDATE, topic, null, null, null, null, null,
                null, PUSH_TOKEN, PUSH_MAGIC, true, userChannel);
    }

    private static DeviceCheckInMessage checkOut() {
        return new DeviceCheckInMessage(DeviceCheckInMessageType.CHECK_OUT, null, null, null, null, null, null,
                null, null, null, false, false);
    }

    @Nested
    @DisplayName("Refusals before any change")
    class Refusals {

        @Test
        @DisplayName("UserAuthenticate answers 410 and locks nothing")
        void userAuthenticateIsGone() {
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceCheckInMessage message = new DeviceCheckInMessage(DeviceCheckInMessageType.USER_AUTHENTICATE,
                    TOPIC, null, null, null, null, null, null, null, null, false, false);

            assertThrows(GoneException.class, () -> service.checkIn(principal(active), message));

            verifyNoInteractions(deviceRepository, auditService);
        }

        @Test
        @DisplayName("A TokenUpdate naming a user answers 410 and stores no token")
        void userTokenUpdateIsGone() {
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);

            assertThrows(GoneException.class, () -> service.checkIn(principal(active), tokenUpdate(TOPIC, true)));

            assertNull(active.getPushToken());
            verifyNoInteractions(deviceRepository);
        }

        @Test
        @DisplayName("A topic other than the connection's push topic answers 401")
        void otherTopicIsRefused() {
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);

            assertThrows(UnauthorizedException.class,
                    () -> service.checkIn(principal(active), tokenUpdate("com.apple.mgmt.other", false)));

            assertNull(active.getPushToken());
            verifyNoInteractions(deviceRepository);
        }

        @Test
        @DisplayName("A deleted device answers 401")
        void deletedDeviceIsRefused() {
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            when(deviceRepository.findByIdAndOrganizationIdForUpdate(DEVICE_ID, ORGANIZATION_ID))
                    .thenReturn(Optional.empty());

            assertThrows(UnauthorizedException.class, () -> service.checkIn(principal(active), checkOut()));

            assertEquals(DeviceEnrollmentStatus.ACTIVE, active.getStatus());
        }

        @Test
        @DisplayName("An enrollment that became INACTIVE meanwhile answers 401")
        void inactiveEnrollmentIsRefused() {
            DeviceEnrollment inactive = enrollment(DeviceEnrollmentStatus.INACTIVE, null);

            assertThrows(UnauthorizedException.class,
                    () -> service.checkIn(principal(inactive), tokenUpdate(TOPIC, false)));

            assertNull(inactive.getPushToken());
        }
    }

    @Nested
    @DisplayName("Authenticate")
    class Authenticate {

        @Test
        @DisplayName("A PENDING enrollment with the attested serial and UDID becomes AUTHENTICATED and is audited")
        void authenticatesPendingEnrollment() {
            DeviceEnrollment pending = enrollment(DeviceEnrollmentStatus.PENDING, null);

            service.checkIn(principal(pending), authenticate(SERIAL, UDID));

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
        @DisplayName("Another serial number or UDID answers 401 and leaves the enrollment PENDING")
        void otherIdentityIsRefused() {
            DeviceEnrollment pending = enrollment(DeviceEnrollmentStatus.PENDING, null);

            assertThrows(UnauthorizedException.class,
                    () -> service.checkIn(principal(pending), authenticate(SERIAL, "ANOTHER-UDID")));

            assertEquals(DeviceEnrollmentStatus.PENDING, pending.getStatus());
            verifyNoInteractions(auditService);
        }

        @Test
        @DisplayName("Authenticate on an ACTIVE enrollment answers 401")
        void activeEnrollmentIsRefused() {
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);

            assertThrows(UnauthorizedException.class,
                    () -> service.checkIn(principal(active), authenticate(SERIAL, UDID)));

            assertEquals(DeviceEnrollmentStatus.ACTIVE, active.getStatus());
        }
    }

    @Nested
    @DisplayName("TokenUpdate")
    class TokenUpdate {

        @Test
        @DisplayName("The first TokenUpdate makes the enrollment ACTIVE and replaces the older one, keeping its lock")
        void promotesAndReplaces() {
            DeviceEnrollment older = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceEnrollment authenticated = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);
            activeEnrollmentIs(older);

            service.checkIn(principal(authenticated), tokenUpdate(TOPIC, false));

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
        }

        @Test
        @DisplayName("A TokenUpdate on an ACTIVE enrollment stores the new token and promotes nothing")
        void storesTokenOnActiveEnrollment() {
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            active.setPushToken(null);

            service.checkIn(principal(active), tokenUpdate(TOPIC, false));

            assertEquals(PUSH_TOKEN, active.getPushToken());
            verify(deviceEnrollmentRepository, never()).saveAndFlush(any());
            verifyNoInteractions(auditService);
        }

        @Test
        @DisplayName("A TokenUpdate on a PENDING first enrollment answers 401")
        void pendingFirstEnrollmentIsRefused() {
            DeviceEnrollment pending = enrollment(DeviceEnrollmentStatus.PENDING, null);

            assertThrows(UnauthorizedException.class,
                    () -> service.checkIn(principal(pending), tokenUpdate(TOPIC, false)));

            assertEquals(DeviceEnrollmentStatus.PENDING, pending.getStatus());
            assertNull(pending.getPushToken());
        }

        @Test
        @DisplayName("A PENDING renewal of the ACTIVE enrollment is promoted and takes over its commands")
        void promotesRenewal() {
            DeviceEnrollment renewed = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceEnrollment renewal = enrollment(DeviceEnrollmentStatus.PENDING, renewed.getId());
            activeEnrollmentIs(renewed);

            service.checkIn(principal(renewal), tokenUpdate(TOPIC, false));

            assertEquals(DeviceDeactivationReason.RENEWED, renewed.getDeactivationReason());
            verify(deviceCommandRepository).moveRenewedCommands(eq(renewed.getId()), eq(renewal.getId()),
                    anyCollection(), eq(DeviceCommandStatus.EXPIRED), any());
            assertEquals(DeviceEnrollmentStatus.ACTIVE, renewal.getStatus());
        }

        @Test
        @DisplayName("A renewal whose renewed enrollment is no longer ACTIVE answers 401")
        void renewalOfInactiveEnrollmentIsRefused() {
            DeviceEnrollment renewal = enrollment(DeviceEnrollmentStatus.PENDING, UUID.randomUUID());
            activeEnrollmentIs(null);

            assertThrows(UnauthorizedException.class,
                    () -> service.checkIn(principal(renewal), tokenUpdate(TOPIC, false)));

            assertEquals(DeviceEnrollmentStatus.PENDING, renewal.getStatus());
        }
    }

    @Nested
    @DisplayName("CheckOut")
    class CheckOut {

        @Test
        @DisplayName("Ends the ACTIVE enrollment, voids unpromoted ones, cancels commands and unenrolls the device")
        void checksOut() {
            DeviceEnrollment active = enrollment(DeviceEnrollmentStatus.ACTIVE, null);
            DeviceEnrollment unpromoted = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);
            when(deviceEnrollmentRepository.findByDeviceIdAndOrganizationIdAndStatusIn(eq(DEVICE_ID),
                    eq(ORGANIZATION_ID), anyCollection())).thenReturn(List.of(unpromoted));

            service.checkIn(principal(active), checkOut());

            assertEquals(DeviceEnrollmentStatus.INACTIVE, active.getStatus());
            assertEquals(DeviceDeactivationReason.CHECKED_OUT, active.getDeactivationReason());
            assertNotNull(active.getDeactivatedAt());
            assertEquals(DeviceDeactivationReason.VOIDED, unpromoted.getDeactivationReason());
            verify(deviceCommandRepository).cancelOpenCommands(eq(active.getId()), anyCollection(),
                    eq(DeviceCommandStatus.CANCELED), any());
            verify(deviceEnrollmentRequestRepository).expireOpenRequests(eq(ORGANIZATION_ID), eq(SERIAL),
                    any(Instant.class));
            assertEquals(DeviceStatus.UNENROLLED, device.getStatus());
            verify(auditLogMapper).toRequest(eq(ORGANIZATION_ID), eq(null),
                    eq(DeviceCheckInConstant.AUDIT_ACTION_CHECKED_OUT), eq(DeviceCheckInConstant.AUDIT_ENTITY_TYPE),
                    eq(active.getId()), any(), any());
            verifyNoInteractions(appleConnectionQueryService);
        }

        @Test
        @DisplayName("CheckOut on an AUTHENTICATED first enrollment answers 401")
        void authenticatedFirstEnrollmentIsRefused() {
            DeviceEnrollment authenticated = enrollment(DeviceEnrollmentStatus.AUTHENTICATED, null);

            assertThrows(UnauthorizedException.class, () -> service.checkIn(principal(authenticated), checkOut()));

            assertEquals(DeviceEnrollmentStatus.AUTHENTICATED, authenticated.getStatus());
            assertEquals(DeviceStatus.PENDING, device.getStatus());
        }
    }
}
