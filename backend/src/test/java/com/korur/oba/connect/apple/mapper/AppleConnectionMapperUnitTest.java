package com.korur.oba.connect.apple.mapper;

// 1. Framework-level
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;

/**
 * Purpose:
 * Pins every field of the Apple connection response and of its audit values, and that neither carries
 * key material.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@DisplayName("Mapping an Apple connection")
class AppleConnectionMapperUnitTest {

    // Stands in for every stored secret; it must never reach a response or an audit row.
    private static final String STORED_SECRET = "plain-text-that-must-never-be-printed";

    private final AppleConnectionMapper mapper = new AppleConnectionMapper();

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
}
