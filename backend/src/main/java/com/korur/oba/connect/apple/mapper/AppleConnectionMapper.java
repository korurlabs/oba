package com.korur.oba.connect.apple.mapper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.security.cert.X509Certificate;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.connect.apple.constant.AppleConnectionConstant;
import com.korur.oba.connect.apple.constant.AppleConnectionKeyConstant;
import com.korur.oba.connect.apple.dto.AppleDeviceConnection;
import com.korur.oba.connect.apple.dto.response.AppleConnectionResponse;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.connect.apple.enums.AppleConnectionKeyRole;
import com.korur.oba.connect.apple.enums.AppleCredentialSource;
import com.korur.oba.connect.apple.helper.AppleCredentialHelper;
import com.korur.oba.connect.apple.helper.AppleEnrollmentHelper;

/**
 * Purpose:
 * Builds the responses of an organization's Apple connection.
 *
 * Bigger picture:
 * The response carries the state and the expiry dates of the credentials, never a private key, a
 * certificate body or the server token. The device view reads only the public device CA certificate, so
 * no field of the entity that holds key material is read here. Called only inside a transaction of the
 * Apple connection services.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class AppleConnectionMapper {

    private final AppleCredentialHelper appleCredentialHelper;
    private final AppleEnrollmentHelper appleEnrollmentHelper;
    private final Clock clock;

    /**
     * Purpose:
     * Maps one connection to its response.
     *
     * @param connection the connection
     * @return the response
     */
    public AppleConnectionResponse toResponse(AppleConnection connection) {
        // A push request is waiting for its certificate while its key is held apart from the working one.
        boolean apnsRenewalPending = connection.getApnsPendingKeyEncrypted() != null;

        return AppleConnectionResponse.builder()
                .id(connection.getId())
                .status(connection.getStatus())
                .lastError(connection.getLastError())
                .lastVerifiedAt(connection.getLastVerifiedAt())
                .deviceCaNotAfter(connection.getDeviceCaNotAfter())
                .profileSigningNotAfter(connection.getProfileSigningNotAfter())
                .filevaultEscrowNotAfter(connection.getFilevaultEscrowNotAfter())
                .abmCertificateNotAfter(connection.getAbmNotAfter())
                .abmTokenNotAfter(connection.getAbmTokenNotAfter())
                .apnsCertificateNotAfter(connection.getApnsCertificateNotAfter())
                .apnsTopic(connection.getApnsTopic())
                .apnsRenewalPending(apnsRenewalPending)
                .createdAt(connection.getCreatedAt())
                .updatedAt(connection.getUpdatedAt())
                .build();
    }

    /**
     * Purpose:
     * Maps the organization's connections to their responses, in the given order.
     *
     * @param connections the connections; an organization has at most one
     * @return one response per connection
     */
    public List<AppleConnectionResponse> toListResponses(List<AppleConnection> connections) {
        // One response per connection, in the given order
        return buildResponses(connections);
    }

    /**
     * Purpose:
     * Describes a connection for an audit row: its status, the expiry of every credential, the push
     * topic and whether a push request waits for its certificate.
     *
     * Bigger picture:
     * An unexpected token or certificate swap shows in the audit trail as a changed expiry or topic,
     * without the trail ever holding key material.
     *
     * @param connection the connection
     * @return the audit values, dates as ISO 8601 text in UTC and null where nothing is stored yet
     */
    public Map<String, Object> toAuditValues(AppleConnection connection) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put(AppleConnectionConstant.AUDIT_FIELD_STATUS, connection.getStatus().name());
        values.put(AppleConnectionConstant.AUDIT_FIELD_DEVICE_CA_NOT_AFTER,
                formatInstant(connection.getDeviceCaNotAfter()));
        values.put(AppleConnectionConstant.AUDIT_FIELD_PROFILE_SIGNING_NOT_AFTER,
                formatInstant(connection.getProfileSigningNotAfter()));
        values.put(AppleConnectionConstant.AUDIT_FIELD_FILEVAULT_ESCROW_NOT_AFTER,
                formatInstant(connection.getFilevaultEscrowNotAfter()));
        values.put(AppleConnectionConstant.AUDIT_FIELD_ABM_CERTIFICATE_NOT_AFTER,
                formatInstant(connection.getAbmNotAfter()));
        values.put(AppleConnectionConstant.AUDIT_FIELD_ABM_TOKEN_NOT_AFTER,
                formatInstant(connection.getAbmTokenNotAfter()));
        values.put(AppleConnectionConstant.AUDIT_FIELD_APNS_CERTIFICATE_NOT_AFTER,
                formatInstant(connection.getApnsCertificateNotAfter()));
        values.put(AppleConnectionConstant.AUDIT_FIELD_APNS_TOPIC, connection.getApnsTopic());
        values.put(AppleConnectionConstant.AUDIT_FIELD_APNS_RENEWAL_PENDING,
                connection.getApnsPendingKeyEncrypted() != null);
        return values;
    }

    private List<AppleConnectionResponse> buildResponses(List<AppleConnection> connections) {
        List<AppleConnectionResponse> responses = new ArrayList<>();
        for (AppleConnection connection : connections) {
            responses.add(toResponse(connection));
        }
        return responses;
    }

    // The audit column is JSON, so a date is stored as its ISO 8601 text; a missing one stays null.
    private static String formatInstant(Instant value) {
        if (value == null) {
            return null;
        }
        return value.toString();
    }

    /**
     * Purpose:
     * Maps the connection of a device path to what its Macs are routed and checked against.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-24
     * @param connection the connection, or empty
     * @return the device view, empty when the connection is
     */
    public Optional<AppleDeviceConnection> toDeviceConnection(Optional<AppleConnection> connection) {
        // An unknown connection has no device view.
        if (connection.isEmpty()) {
            return Optional.empty();
        }
        AppleConnection found = connection.get();
        // Decide whether a new Mac may enroll through it today.
        boolean enrollmentOpen = appleEnrollmentHelper.isEnrollmentOpen(found, Instant.now(clock));
        // Read the device CA the Mac's identity must chain to.
        X509Certificate deviceCaCertificate = appleCredentialHelper.readCertificate(AppleCredentialSource.STORED,
                String.format(AppleConnectionKeyConstant.CERTIFICATE_LABEL_FORMAT,
                        AppleConnectionKeyRole.DEVICE_CA.getLabel()),
                found.getDeviceCaCertificate());
        // Hand on the organization, the enrollment state, the anchor and the push topic, never a key.
        return Optional.of(new AppleDeviceConnection(found.getId(), found.getOrganizationId(), enrollmentOpen,
                deviceCaCertificate, found.getApnsTopic()));
    }
}
