package com.korur.oba.connect.apple.validator;

// 1. Framework-level
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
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
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.exception.ExceptionDomainAppleError;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.properties.ApplePlatformSettings;
import com.korur.oba.connect.apple.repository.AppleConnectionRepository;
import com.korur.oba.dojo.exception.internal.business.BadRequestException;
import com.korur.oba.dojo.exception.internal.business.ConflictException;
import com.korur.oba.dojo.exception.internal.business.NotFoundException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.service.DeviceEnrollmentQueryService;

/**
 * Purpose:
 * Pins the rules of an organization's Apple connection: another organization's connection reads as
 * missing, an organization has one connection, an enrolled Mac blocks the delete, and the push steps need
 * the vendor pair, a waiting request, a small file and an unchanged MDM push topic.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Checking the rules of an Apple connection")
class AppleConnectionValidatorUnitTest {

    private final UUID organizationId = UUID.randomUUID();
    private final UUID connectionId = UUID.randomUUID();

    @Mock
    private AppleConnectionRepository appleConnectionRepository;

    @Mock
    private DeviceEnrollmentQueryService deviceEnrollmentQueryService;

    @Mock
    private LoggingService loggingService;

    private AppleConnectionValidator validator;

    @BeforeEach
    void setUp() {
        validator = aValidator(new ApplePlatformSettings(null, null, null));
    }

    private AppleConnectionValidator aValidator(ApplePlatformSettings settings) {
        return new AppleConnectionValidator(appleConnectionRepository, deviceEnrollmentQueryService, settings,
                loggingService);
    }

    private AppleConnection aConnection() {
        return AppleConnection.builder().id(connectionId).organizationId(organizationId).build();
    }

    @Nested
    @DisplayName("ensureConnectionExists")
    class EnsureConnectionExists {

        @Test
        @DisplayName("The organization's connection is returned")
        void connectionOfTheOrganization_isReturned() {
            // Arrange: the organization has the connection.
            AppleConnection connection = aConnection();
            when(appleConnectionRepository.findByIdAndOrganizationId(connectionId, organizationId))
                    .thenReturn(Optional.of(connection));

            // Act: the connection is checked.
            AppleConnection found = validator.ensureConnectionExists(organizationId, connectionId);

            // Assert: it is the stored connection.
            assertThat(found).isSameAs(connection);
        }

        @Test
        @DisplayName("A connection of another organization is refused as not found")
        void connectionOfAnotherOrganization_isNotFound() {
            // Arrange: the organization has no connection with the id.
            when(appleConnectionRepository.findByIdAndOrganizationId(connectionId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert: the check answers APL_NOT_001.
            assertThatThrownBy(() -> validator.ensureConnectionExists(organizationId, connectionId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("ensureNoConnectionYet")
    class EnsureNoConnectionYet {

        @Test
        @DisplayName("An organization without a connection passes")
        void noConnection_passes() {
            // Arrange: the organization has no connection.
            when(appleConnectionRepository.findByOrganizationId(organizationId)).thenReturn(Optional.empty());

            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureNoConnectionYet(organizationId)).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A second connection is refused with a conflict")
        void existingConnection_isConflict() {
            // Arrange: the organization already has its connection.
            when(appleConnectionRepository.findByOrganizationId(organizationId))
                    .thenReturn(Optional.of(aConnection()));

            // Act and Assert: the check answers APL_STA_001.
            assertThatThrownBy(() -> validator.ensureNoConnectionYet(organizationId))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.STA_APPLE_CONNECTION_EXISTS.getCode());
        }
    }

    @Nested
    @DisplayName("ensureNoEnrolledMac")
    class EnsureNoEnrolledMac {

        @Test
        @DisplayName("A connection whose organization has no open enrollment may be deleted")
        void noOpenEnrollment_passes() {
            // Arrange: every enrollment of the organization has ended.
            when(deviceEnrollmentQueryService.hasOpenEnrollment(organizationId)).thenReturn(false);

            // Act and Assert: the check passes.
            assertThatCode(() -> validator.ensureNoEnrolledMac(aConnection())).doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A connection whose organization still has an enrolled Mac is refused with a conflict")
        void openEnrollment_isConflict() {
            // Arrange: a Mac of the organization is still enrolled.
            when(deviceEnrollmentQueryService.hasOpenEnrollment(organizationId)).thenReturn(true);

            // Act and Assert: the check answers APL_STA_002.
            assertThatThrownBy(() -> validator.ensureNoEnrolledMac(aConnection()))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.STA_APPLE_CONNECTION_IN_USE.getCode());
        }
    }

    @Nested
    @DisplayName("ensureConnectionExistsForUpdate")
    class EnsureConnectionExistsForUpdate {

        @Test
        @DisplayName("The organization's connection is returned locked")
        void connectionOfTheOrganization_isReturned() {
            // Arrange
            AppleConnection connection = aConnection();
            when(appleConnectionRepository.findByIdAndOrganizationIdForUpdate(connectionId, organizationId))
                    .thenReturn(Optional.of(connection));

            // Act and Assert
            assertThat(validator.ensureConnectionExistsForUpdate(organizationId, connectionId)).isSameAs(connection);
        }

        @Test
        @DisplayName("A connection of another organization answers APL_NOT_001")
        void connectionOfAnotherOrganization_isNotFound() {
            // Arrange
            when(appleConnectionRepository.findByIdAndOrganizationIdForUpdate(connectionId, organizationId))
                    .thenReturn(Optional.empty());

            // Act and Assert
            assertThatThrownBy(() -> validator.ensureConnectionExistsForUpdate(organizationId, connectionId))
                    .isInstanceOf(NotFoundException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.NOT_APPLE_CONNECTION_FOUND.getCode());
        }
    }

    @Nested
    @DisplayName("ensureMdmVendorConfigured")
    class EnsureMdmVendorConfigured {

        @Test
        @DisplayName("Without the vendor pair the request answers APL_STA_003")
        void vendorNotConfigured_isConflict() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureMdmVendorConfigured())
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.STA_APPLE_MDM_VENDOR_NOT_CONFIGURED.getCode());
        }

        @Test
        @DisplayName("With the vendor pair the check passes")
        void vendorConfigured_passes() {
            // Arrange: a throwaway vendor pair.
            Credential vendor = AppleCredentialTestData.rsa("Throwaway MDM Vendor", Instant.now().plus(30,
                    ChronoUnit.DAYS));
            AppleConnectionValidator configured = aValidator(new ApplePlatformSettings(vendor.certificate(),
                    vendor.keyPair().getPrivate(), null));

            // Act and Assert
            assertThatCode(configured::ensureMdmVendorConfigured).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("ensureApnsRequestPending")
    class EnsureApnsRequestPending {

        @Test
        @DisplayName("A connection with no waiting request answers APL_STA_004")
        void noPendingKey_isConflict() {
            // Act and Assert
            assertThatThrownBy(() -> validator.ensureApnsRequestPending(aConnection()))
                    .isInstanceOf(ConflictException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.STA_APPLE_APNS_REQUEST_MISSING.getCode());
        }

        @Test
        @DisplayName("A connection with a waiting request passes")
        void pendingKey_passes() {
            // Arrange
            AppleConnection connection = aConnection();
            connection.setApnsPendingKeyEncrypted("encrypted:pending");

            // Act and Assert
            assertThatCode(() -> validator.ensureApnsRequestPending(connection)).doesNotThrowAnyException();
        }
    }

    @Nested
    @DisplayName("ensureCertificateUploadable")
    class EnsureCertificateUploadable {

        private MockMultipartFile aFileOf(int bytes) {
            return new MockMultipartFile("file", "push.pem", "application/x-pem-file", new byte[bytes]);
        }

        @Test
        @DisplayName("A missing file part is a validation error")
        void missingFile_isValidationError() {
            assertThatThrownBy(() -> validator.ensureCertificateUploadable(null))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        @DisplayName("An empty file is a validation error")
        void emptyFile_isValidationError() {
            assertThatThrownBy(() -> validator.ensureCertificateUploadable(aFileOf(0)))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        @DisplayName("A file of exactly 64 KiB passes")
        void fileAtLimit_passes() {
            assertThatCode(() -> validator.ensureCertificateUploadable(aFileOf(64 * 1024)))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A file one byte above 64 KiB answers 413")
        void fileAboveLimit_isTooLarge() {
            assertThatThrownBy(() -> validator.ensureCertificateUploadable(aFileOf(64 * 1024 + 1)))
                    .isInstanceOf(ApplicationException.class)
                    .hasFieldOrPropertyWithValue("statusCode", HttpStatus.PAYLOAD_TOO_LARGE);
        }
    }

    @Nested
    @DisplayName("ensureServerTokenUploadable")
    class EnsureServerTokenUploadable {

        private MockMultipartFile aFileOf(int bytes) {
            return new MockMultipartFile("file", "smime.p7m", "application/pkcs7-mime", new byte[bytes]);
        }

        @Test
        @DisplayName("A missing file part is a validation error")
        void missingFile_isValidationError() {
            assertThatThrownBy(() -> validator.ensureServerTokenUploadable(null))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        @DisplayName("An empty file is a validation error")
        void emptyFile_isValidationError() {
            assertThatThrownBy(() -> validator.ensureServerTokenUploadable(aFileOf(0)))
                    .isInstanceOf(ValidationException.class);
        }

        @Test
        @DisplayName("A file of exactly 64 KiB passes")
        void fileAtLimit_passes() {
            assertThatCode(() -> validator.ensureServerTokenUploadable(aFileOf(64 * 1024)))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A file one byte above 64 KiB answers 413")
        void fileAboveLimit_isTooLarge() {
            assertThatThrownBy(() -> validator.ensureServerTokenUploadable(aFileOf(64 * 1024 + 1)))
                    .isInstanceOf(ApplicationException.class)
                    .hasFieldOrPropertyWithValue("statusCode", HttpStatus.PAYLOAD_TOO_LARGE);
        }
    }

    @Nested
    @DisplayName("ensureApnsTopic")
    class EnsureApnsTopic {

        @Test
        @DisplayName("An MDM push topic passes")
        void mdmTopic_passes() {
            assertThatCode(() -> validator.ensureApnsTopic("com.apple.mgmt.External.0f3c"))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("No topic, another kind of topic or the bare prefix answers APL_API_007")
        void otherTopics_areRefused() {
            assertThatThrownBy(() -> validator.ensureApnsTopic(null))
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.API_APPLE_APNS_TOPIC_MISSING.getCode());
            assertThatThrownBy(() -> validator.ensureApnsTopic("com.example.app"))
                    .isInstanceOf(BadRequestException.class);
            assertThatThrownBy(() -> validator.ensureApnsTopic("com.apple.mgmt."))
                    .isInstanceOf(BadRequestException.class);
        }
    }

    @Nested
    @DisplayName("ensureApnsTopicUnchanged")
    class EnsureApnsTopicUnchanged {

        @Test
        @DisplayName("The first certificate sets the topic")
        void noStoredTopic_passes() {
            assertThatCode(() -> validator.ensureApnsTopicUnchanged(aConnection(), "com.apple.mgmt.External.a"))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("A renewal with the stored topic passes")
        void sameTopic_passes() {
            AppleConnection connection = aConnection();
            connection.setApnsTopic("com.apple.mgmt.External.a");
            assertThatCode(() -> validator.ensureApnsTopicUnchanged(connection, "com.apple.mgmt.External.a"))
                    .doesNotThrowAnyException();
        }

        @Test
        @DisplayName("Another topic answers APL_API_006")
        void otherTopic_isRefused() {
            AppleConnection connection = aConnection();
            connection.setApnsTopic("com.apple.mgmt.External.a");
            assertThatThrownBy(() -> validator.ensureApnsTopicUnchanged(connection, "com.apple.mgmt.External.b"))
                    .isInstanceOf(BadRequestException.class)
                    .hasFieldOrPropertyWithValue("errorCode",
                            ExceptionDomainAppleError.API_APPLE_APNS_TOPIC_CHANGED.getCode());
        }
    }
}
