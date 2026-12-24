package com.korur.oba.connect.apple.mapper;

// 1. Framework-level
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

// 3. Java SDK
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData;
import com.korur.oba.connect.apple.fixture.AppleCredentialTestData.Credential;
import com.korur.oba.connect.apple.helper.AppleCredentialHelper;
import com.korur.oba.connect.apple.helper.AppleEnrollmentHelper;
import com.korur.oba.connect.apple.validator.AppleCredentialValidator;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Pins every field of the Apple connection response, of its audit values and of its device view, and
 * that none carries key material.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-24
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("Mapping an Apple connection")
class AppleConnectionMapperUnitTest {

    // Stands in for every stored secret; it must never reach a response or an audit row.
    private static final String STORED_SECRET = "plain-text-that-must-never-be-printed";
    private static final Instant NOW = Instant.parse("2026-12-20T12:00:00Z");

    @Mock
    private LoggingService loggingService;
    @Mock
    private AppleEnrollmentHelper appleEnrollmentHelper;

    private AppleConnectionMapper mapper;

    @BeforeEach
    void setUp() {
        AppleCredentialHelper credentialHelper =
                new AppleCredentialHelper(new AppleCredentialValidator(loggingService), loggingService);
        mapper = new AppleConnectionMapper(credentialHelper, appleEnrollmentHelper, Clock.fixed(NOW, ZoneOffset.UTC));
    }

    // A connection with every field set to a distinct value, a push renewal in progress included.
    private static AppleConnection aFullConnection() {
        return AppleConnection.builder()
                .id(UUID.randomUUID())
                .organizationId(UUID.randomUUID())
                .createdById(UUID.randomUUID())
                .status(AppleConnectionStatus.FAILING)
                .lastError("APL_UPS_001")
                .lastVerifiedAt(Instant.parse("2026-12-19T04:30:00Z"))
                .deviceCaCertificate("device-ca-certificate")
                .deviceCaKeyEncrypted(STORED_SECRET)
                .deviceCaNotAfter(Instant.parse("2046-12-20T09:30:00Z"))
                .profileSigningCertificate("profile-signing-certificate")
                .profileSigningKeyEncrypted(STORED_SECRET)
                .profileSigningNotAfter(Instant.parse("2031-12-20T09:30:00Z"))
                .filevaultEscrowCertificate("filevault-escrow-certificate")
                .filevaultEscrowKeyEncrypted(STORED_SECRET)
                .filevaultEscrowNotAfter(Instant.parse("2045-12-20T09:30:00Z"))
                .abmCertificate("abm-certificate")
                .abmKeyEncrypted(STORED_SECRET)
                .abmNotAfter(Instant.parse("2030-12-20T09:30:00Z"))
                .abmServerTokenEncrypted(STORED_SECRET)
                .abmTokenNotAfter(Instant.parse("2027-11-20T09:30:00Z"))
                .apnsCertificate("apns-certificate")
                .apnsKeyEncrypted(STORED_SECRET)
                .apnsCertificateNotAfter(Instant.parse("2027-10-20T09:30:00Z"))
                .apnsTopic("com.apple.mgmt.External.topic")
                .apnsPendingKeyEncrypted(STORED_SECRET)
                .createdAt(Instant.parse("2026-12-20T09:30:00Z"))
                .updatedAt(Instant.parse("2026-12-20T10:30:00Z"))
                .build();
    }

    @Nested
    @DisplayName("toResponse")
    class ToResponse {

        @Test
        @DisplayName("Every field of the connection is mapped and no key material is")
        void fullConnection_mapsEveryField() {
            // Arrange: a connection with every field set.
            AppleConnection connection = aFullConnection();

            // Act: the connection is mapped.
            AppleConnectionResponse response = mapper.toResponse(connection);

            // Assert: every field carries its value.
            assertThat(response.id()).isEqualTo(connection.getId());
            assertThat(response.status()).isEqualTo(AppleConnectionStatus.FAILING);
            assertThat(response.lastError()).isEqualTo("APL_UPS_001");
            assertThat(response.lastVerifiedAt()).isEqualTo(Instant.parse("2026-12-19T04:30:00Z"));
            assertThat(response.deviceCaNotAfter()).isEqualTo(Instant.parse("2046-12-20T09:30:00Z"));
            assertThat(response.profileSigningNotAfter()).isEqualTo(Instant.parse("2031-12-20T09:30:00Z"));
            assertThat(response.filevaultEscrowNotAfter()).isEqualTo(Instant.parse("2045-12-20T09:30:00Z"));
            assertThat(response.abmCertificateNotAfter()).isEqualTo(Instant.parse("2030-12-20T09:30:00Z"));
            assertThat(response.abmTokenNotAfter()).isEqualTo(Instant.parse("2027-11-20T09:30:00Z"));
            assertThat(response.apnsCertificateNotAfter()).isEqualTo(Instant.parse("2027-10-20T09:30:00Z"));
            assertThat(response.apnsTopic()).isEqualTo("com.apple.mgmt.External.topic");
            assertThat(response.apnsRenewalPending()).isTrue();
            assertThat(response.createdAt()).isEqualTo(Instant.parse("2026-12-20T09:30:00Z"));
            assertThat(response.updatedAt()).isEqualTo(Instant.parse("2026-12-20T10:30:00Z"));
            // Assert: no stored secret appears anywhere in the response.
            assertThat(response.toString()).doesNotContain(STORED_SECRET);
        }

        @Test
        @DisplayName("A new connection has no uploads and no push renewal pending")
        void newConnection_hasNullUploadsAndNoRenewal() {
            // Arrange: a connection as create leaves it, with only the generated pairs.
            AppleConnection connection = aFullConnection();
            connection.setStatus(AppleConnectionStatus.PENDING);
            connection.setLastError(null);
            connection.setLastVerifiedAt(null);
            connection.setAbmServerTokenEncrypted(null);
            connection.setAbmTokenNotAfter(null);
            connection.setApnsCertificate(null);
            connection.setApnsKeyEncrypted(null);
            connection.setApnsCertificateNotAfter(null);
            connection.setApnsTopic(null);
            connection.setApnsPendingKeyEncrypted(null);

            // Act: the connection is mapped.
            AppleConnectionResponse response = mapper.toResponse(connection);

            // Assert: the values not uploaded yet are null and no renewal is pending.
            assertThat(response.status()).isEqualTo(AppleConnectionStatus.PENDING);
            assertThat(response.lastError()).isNull();
            assertThat(response.lastVerifiedAt()).isNull();
            assertThat(response.abmTokenNotAfter()).isNull();
            assertThat(response.apnsCertificateNotAfter()).isNull();
            assertThat(response.apnsTopic()).isNull();
            assertThat(response.apnsRenewalPending()).isFalse();
        }
    }

    @Nested
    @DisplayName("toListResponses")
    class ToListResponses {

        @Test
        @DisplayName("Each connection becomes one response in the given order")
        void connections_mapInOrder() {
            // Arrange: two connections.
            AppleConnection first = aFullConnection();
            AppleConnection second = aFullConnection();

            // Act: the list is mapped.
            List<AppleConnectionResponse> responses = mapper.toListResponses(List.of(first, second));

            // Assert: one response per connection, in order.
            assertThat(responses).extracting(AppleConnectionResponse::id).containsExactly(first.getId(),
                    second.getId());
        }

        @Test
        @DisplayName("No connection maps to an empty list")
        void noConnection_mapsToEmptyList() {
            // Act: an empty list is mapped.
            List<AppleConnectionResponse> responses = mapper.toListResponses(List.of());

            // Assert: the answer is empty.
            assertThat(responses).isEmpty();
        }
    }

    @Nested
    @DisplayName("toAuditValues")
    class ToAuditValues {

        @Test
        @DisplayName("The audit values hold the status, every expiry and the topic, never key material")
        void fullConnection_describesPublicFactsOnly() {
            // Arrange: a connection with every field set.
            AppleConnection connection = aFullConnection();

            // Act: the audit values are built.
            Map<String, Object> values = mapper.toAuditValues(connection);

            // Assert: every public fact is there, dates as ISO 8601 text.
            assertThat(values).containsOnlyKeys("status", "deviceCaNotAfter", "profileSigningNotAfter",
                    "filevaultEscrowNotAfter", "abmCertificateNotAfter", "abmTokenNotAfter",
                    "apnsCertificateNotAfter", "apnsTopic", "apnsRenewalPending");
            assertThat(values.get("status")).isEqualTo("FAILING");
            assertThat(values.get("deviceCaNotAfter")).isEqualTo("2046-12-20T09:30:00Z");
            assertThat(values.get("profileSigningNotAfter")).isEqualTo("2031-12-20T09:30:00Z");
            assertThat(values.get("filevaultEscrowNotAfter")).isEqualTo("2045-12-20T09:30:00Z");
            assertThat(values.get("abmCertificateNotAfter")).isEqualTo("2030-12-20T09:30:00Z");
            assertThat(values.get("abmTokenNotAfter")).isEqualTo("2027-11-20T09:30:00Z");
            assertThat(values.get("apnsCertificateNotAfter")).isEqualTo("2027-10-20T09:30:00Z");
            assertThat(values.get("apnsTopic")).isEqualTo("com.apple.mgmt.External.topic");
            // Assert: no stored secret is among the values.
            assertThat(values.values()).doesNotContain(STORED_SECRET);
        }

        @Test
        @DisplayName("A value not uploaded yet is null in the audit values")
        void missingUploads_areNull() {
            // Arrange: a connection without a server token or push certificate.
            AppleConnection connection = aFullConnection();
            connection.setAbmTokenNotAfter(null);
            connection.setApnsCertificateNotAfter(null);
            connection.setApnsTopic(null);

            // Act: the audit values are built.
            Map<String, Object> values = mapper.toAuditValues(connection);

            // Assert: the missing values are present as null.
            assertThat(values).containsEntry("abmTokenNotAfter", null);
            assertThat(values).containsEntry("apnsCertificateNotAfter", null);
            assertThat(values).containsEntry("apnsTopic", null);
        }
    }

    @Nested
    @DisplayName("toDeviceConnection")
    class ToDeviceConnection {

        @Test
        @DisplayName("Every field of the device view comes from the connection, its device CA read from the row")
        void storedConnection_mapsEveryField() {
            // Arrange: a connection with a real device CA that the helper finds open at the fixed time.
            Credential deviceCa = AppleCredentialTestData.ecP384("Ulak Device CA",
                    Instant.parse("2046-12-20T09:30:00Z"));
            AppleConnection connection = aFullConnection();
            connection.setDeviceCaCertificate(deviceCa.certificatePem());
            when(appleEnrollmentHelper.isEnrollmentOpen(connection, NOW)).thenReturn(true);

            // Act: the connection is mapped to its device view.
            Optional<AppleDeviceConnection> deviceConnection = mapper.toDeviceConnection(Optional.of(connection));

            // Assert: every field carries its value and enrollment is open.
            assertThat(deviceConnection).isPresent();
            assertThat(deviceConnection.get().id()).isEqualTo(connection.getId());
            assertThat(deviceConnection.get().organizationId()).isEqualTo(connection.getOrganizationId());
            assertThat(deviceConnection.get().enrollmentOpen()).isTrue();
            assertThat(deviceConnection.get().deviceCaCertificate()).isEqualTo(deviceCa.certificate());
            assertThat(deviceConnection.get().apnsTopic()).isEqualTo("com.apple.mgmt.External.topic");
            // Assert: no stored secret appears anywhere in the device view.
            assertThat(deviceConnection.get().toString()).doesNotContain(STORED_SECRET);
        }

        @Test
        @DisplayName("The device view is closed for enrollment when the helper finds the connection closed")
        void closedConnection_isNotOpenForEnrollment() {
            // Arrange: a connection with a real device CA that the helper finds closed at the fixed time.
            Credential deviceCa = AppleCredentialTestData.ecP384("Ulak Device CA",
                    Instant.parse("2046-12-20T09:30:00Z"));
            AppleConnection connection = aFullConnection();
            connection.setDeviceCaCertificate(deviceCa.certificatePem());
            when(appleEnrollmentHelper.isEnrollmentOpen(connection, NOW)).thenReturn(false);

            // Act: the connection is mapped to its device view.
            Optional<AppleDeviceConnection> deviceConnection = mapper.toDeviceConnection(Optional.of(connection));

            // Assert: no new Mac may enroll through it.
            assertThat(deviceConnection).isPresent();
            assertThat(deviceConnection.get().enrollmentOpen()).isFalse();
        }

        @Test
        @DisplayName("An unknown connection has no device view")
        void emptyConnection_isEmpty() {
            // Arrange: no connection was found.
            Optional<AppleConnection> connection = Optional.empty();

            // Act: the missing connection is mapped.
            Optional<AppleDeviceConnection> deviceConnection = mapper.toDeviceConnection(connection);

            // Assert: there is no device view.
            assertThat(deviceConnection).isEmpty();
        }
    }
}
