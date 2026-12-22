package com.korur.oba.connect.apple.validator;

// 2. Third-party
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.UlakDevicePrincipal;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.UlakMdmSignatureTestData;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.dto.DeviceSignerEnrollment;
import com.korur.oba.shrine.device.enums.DeviceEnrollmentStatus;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;

/**
 * Unit tests of the device signature check: each rule that refuses a check-in, and the one path that
 * admits it.
 *
 * @docType TEST
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Checking a Mac's Mdm-Signature")
class AppleMdmSignatureValidatorUnitTest {

    private static final AppleCredentialTestData.Credential DEVICE_CA = UlakMdmSignatureTestData.deviceCa();
    private static final AppleCredentialTestData.Credential IDENTITY = UlakMdmSignatureTestData.identity(DEVICE_CA);
    private static final byte[] BODY = "<plist><dict><key>MessageType</key><string>Idle</string></dict></plist>"
            .getBytes(StandardCharsets.UTF_8);

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();
    private final UUID deviceId = UUID.randomUUID();
    private final UUID enrollmentId = UUID.randomUUID();

    @Mock
    private DeviceEnrollmentQueryService deviceEnrollmentQueryService;

    @Mock
    private LoggingService loggingService;

    private AppleMdmSignatureValidator validator;
    private AppleDeviceConnection connection;

    @BeforeEach
    void setUp() {
        validator = new AppleMdmSignatureValidator(deviceEnrollmentQueryService, loggingService);
        connection = new AppleDeviceConnection(connectionId, organizationId, false, DEVICE_CA.certificate(),
                "com.apple.mgmt.External.test");
    }

    private void givenEnrollment(UUID enrollmentOrganizationId, DeviceEnrollmentStatus status) {
        when(deviceEnrollmentQueryService.findSignerEnrollment(UlakMdmSignatureTestData.fingerprint(
                IDENTITY.certificate()))).thenReturn(Optional.of(new DeviceSignerEnrollment(enrollmentId,
                enrollmentOrganizationId, deviceId, status)));
    }

    @Nested
    @DisplayName("authenticate")
    class Authenticate {

        @Test
        @DisplayName("A body signed by an ACTIVE enrollment of the connection's organization is admitted as that Mac")
        void validSignature_returnsPrincipal() {
            // Arrange
            givenEnrollment(organizationId, DeviceEnrollmentStatus.ACTIVE);
            String signature = UlakMdmSignatureTestData.sign(IDENTITY, BODY);

            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, signature, BODY);

            // Assert
            assertEquals(Optional.of(new UlakDevicePrincipal(organizationId, connectionId, deviceId, enrollmentId)),
                    principal);
        }

        @Test
        @DisplayName("A PENDING enrollment is admitted, so its Authenticate can reach the state rules")
        void pendingEnrollment_returnsPrincipal() {
            // Arrange
            givenEnrollment(organizationId, DeviceEnrollmentStatus.PENDING);
            String signature = UlakMdmSignatureTestData.sign(IDENTITY, BODY);

            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, signature, BODY);

            // Assert
            assertTrue(principal.isPresent());
        }

        @Test
        @DisplayName("A signature that is not base64 CMS is refused")
        void unreadableSignature_returnsEmpty() {
            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, "not a signature", BODY);

            // Assert
            assertTrue(principal.isEmpty());
        }

        @Test
        @DisplayName("A signature whose SignerInfos are malformed is refused as unreadable, not a server fault")
        void malformedSignerInfos_returnsEmpty() {
            // Arrange
            String signature = UlakMdmSignatureTestData.signWithMalformedSigners(IDENTITY, BODY);

            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, signature, BODY);

            // Assert
            assertTrue(principal.isEmpty());
            verify(deviceEnrollmentQueryService, never()).findSignerEnrollment(any());
        }

        @Test
        @DisplayName("A signature with a digest outside the allow-list, such as SHA-224, is refused")
        void digestNotAllowed_returnsEmpty() {
            // Arrange
            String signature = UlakMdmSignatureTestData.signWithAlgorithm(IDENTITY, BODY, "SHA224withECDSA");

            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, signature, BODY);

            // Assert
            assertTrue(principal.isEmpty());
            verify(deviceEnrollmentQueryService, never()).findSignerEnrollment(any());
        }

        @Test
        @DisplayName("A SHA-1 signature is admitted, because Macs sign the Mdm-Signature with SHA-1")
        void sha1Signature_returnsPrincipal() {
            // Arrange
            givenEnrollment(organizationId, DeviceEnrollmentStatus.ACTIVE);
            String signature = UlakMdmSignatureTestData.signWithAlgorithm(IDENTITY, BODY, "SHA1withECDSA");

            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, signature, BODY);

            // Assert
            assertTrue(principal.isPresent());
        }

        @Test
        @DisplayName("A SHA-512 signature is admitted")
        void sha512Signature_returnsPrincipal() {
            // Arrange
            givenEnrollment(organizationId, DeviceEnrollmentStatus.ACTIVE);
            String signature = UlakMdmSignatureTestData.signWithAlgorithm(IDENTITY, BODY, "SHA512withECDSA");

            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, signature, BODY);

            // Assert
            assertTrue(principal.isPresent());
        }

        @Test
        @DisplayName("A signature over another body is refused")
        void bodyChanged_returnsEmpty() {
            // Arrange
            String signature = UlakMdmSignatureTestData.sign(IDENTITY, "other".getBytes(StandardCharsets.UTF_8));

            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, signature, BODY);

            // Assert
            assertTrue(principal.isEmpty());
            verify(deviceEnrollmentQueryService, never()).findSignerEnrollment(any());
        }

        @Test
        @DisplayName("A signature with two SignerInfos is refused")
        void twoSigners_returnsEmpty() {
            // Arrange
            AppleCredentialTestData.Credential second = UlakMdmSignatureTestData.identity(DEVICE_CA);
            String signature = UlakMdmSignatureTestData.signTwice(IDENTITY, second, BODY);

            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, signature, BODY);

            // Assert
            assertTrue(principal.isEmpty());
        }

        @Test
        @DisplayName("A bag certificate the signer's SID does not name is never taken as the signer")
        void signerNotInBag_returnsEmpty() {
            // Arrange
            AppleCredentialTestData.Credential other = UlakMdmSignatureTestData.identity(DEVICE_CA);
            String signature = UlakMdmSignatureTestData.signWithOtherBag(other.certificate(), IDENTITY, BODY);

            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, signature, BODY);

            // Assert
            assertTrue(principal.isEmpty());
        }

        @Test
        @DisplayName("An identity issued by another connection's device CA is refused")
        void otherConnectionCa_returnsEmpty() {
            // Arrange
            AppleCredentialTestData.Credential foreign =
                    UlakMdmSignatureTestData.identity(UlakMdmSignatureTestData.deviceCa());
            String signature = UlakMdmSignatureTestData.sign(foreign, BODY);

            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, signature, BODY);

            // Assert
            assertTrue(principal.isEmpty());
            verify(deviceEnrollmentQueryService, never()).findSignerEnrollment(any());
        }

        @Test
        @DisplayName("An identity without the digitalSignature key usage is refused")
        void noDigitalSignature_returnsEmpty() {
            // Arrange
            AppleCredentialTestData.Credential identity = UlakMdmSignatureTestData.identityWithoutSigning(DEVICE_CA);
            String signature = UlakMdmSignatureTestData.sign(identity, BODY);

            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, signature, BODY);

            // Assert
            assertTrue(principal.isEmpty());
        }

        @Test
        @DisplayName("An expired identity is refused")
        void expiredIdentity_returnsEmpty() {
            // Arrange
            AppleCredentialTestData.Credential identity = UlakMdmSignatureTestData.expiredIdentity(DEVICE_CA);
            String signature = UlakMdmSignatureTestData.sign(identity, BODY);

            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, signature, BODY);

            // Assert
            assertTrue(principal.isEmpty());
        }

        @Test
        @DisplayName("A certificate the CA signed but enrollment never issued is refused")
        void noEnrollment_returnsEmpty() {
            // Arrange
            when(deviceEnrollmentQueryService.findSignerEnrollment(any())).thenReturn(Optional.empty());
            String signature = UlakMdmSignatureTestData.sign(IDENTITY, BODY);

            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, signature, BODY);

            // Assert
            assertTrue(principal.isEmpty());
        }

        @Test
        @DisplayName("An enrollment of another organization than the path connection's is refused")
        void otherOrganization_returnsEmpty() {
            // Arrange
            givenEnrollment(UUID.randomUUID(), DeviceEnrollmentStatus.ACTIVE);
            String signature = UlakMdmSignatureTestData.sign(IDENTITY, BODY);

            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, signature, BODY);

            // Assert
            assertTrue(principal.isEmpty());
        }

        @Test
        @DisplayName("The certificate of an INACTIVE enrollment is refused")
        void inactiveEnrollment_returnsEmpty() {
            // Arrange
            givenEnrollment(organizationId, DeviceEnrollmentStatus.INACTIVE);
            String signature = UlakMdmSignatureTestData.sign(IDENTITY, BODY);

            // Act
            Optional<UlakDevicePrincipal> principal = validator.authenticate(connection, signature, BODY);

            // Assert
            assertTrue(principal.isEmpty());
        }
    }
}
