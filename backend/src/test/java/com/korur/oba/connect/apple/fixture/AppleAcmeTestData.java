package com.korur.oba.connect.apple.fixture;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.entity.AppleAcmeAccount;
import com.korur.oba.connect.apple.entity.AppleAcmeNonce;
import com.korur.oba.connect.apple.entity.AppleAcmeOrder;
import com.korur.oba.connect.apple.entity.AppleConnection;
import com.korur.oba.shrine.device.entity.DeviceEnrollmentRequest;

/**
 * Unsaved ACME rows and the connection and enrollment request they hang off, for repository tests. The
 * stored texts are placeholders: the tables hold text and never read a key or certificate.
 */
public final class AppleAcmeTestData {

    private AppleAcmeTestData() {
        throw new UnsupportedOperationException("Test data class should not be instantiated");
    }

    private static final Instant TEN_YEARS_ON = Instant.parse("2036-12-20T00:00:00Z");
    private static final Instant A_DAY_ON = Instant.parse("2026-12-21T08:00:00Z");

    /**
     * A connection of the organization with placeholder key pairs.
     *
     * @param organizationId the organization the connection belongs to
     * @return the unsaved connection
     */
    public static AppleConnection aConnection(UUID organizationId) {
        return AppleConnection.builder()
                .organizationId(organizationId)
                .deviceCaCertificate("device-ca-certificate")
                .deviceCaKeyEncrypted("device-ca-key")
                .deviceCaNotAfter(TEN_YEARS_ON)
                .profileSigningCertificate("profile-signing-certificate")
                .profileSigningKeyEncrypted("profile-signing-key")
                .profileSigningNotAfter(TEN_YEARS_ON)
                .filevaultEscrowCertificate("filevault-escrow-certificate")
                .filevaultEscrowKeyEncrypted("filevault-escrow-key")
                .filevaultEscrowNotAfter(TEN_YEARS_ON)
                .abmCertificate("abm-certificate")
                .abmKeyEncrypted("abm-key")
                .abmNotAfter(TEN_YEARS_ON)
                .build();
    }

    /**
     * An account on the connection, its thumbprint unique per call.
     *
     * @param connection the saved connection
     * @return the unsaved account
     */
    public static AppleAcmeAccount anAccount(AppleConnection connection) {
        return AppleAcmeAccount.builder()
                .organizationId(connection.getOrganizationId())
                .connectionId(connection.getId())
                .jwkThumbprint(UUID.randomUUID().toString())
                .publicJwk("{\"kty\":\"EC\"}")
                .build();
    }

    /**
     * An unused enrollment request of the organization, its hash unique per call.
     *
     * @param organizationId the organization the Mac enrolls into
     * @return the unsaved request
     */
    public static DeviceEnrollmentRequest aRequest(UUID organizationId) {
        return DeviceEnrollmentRequest.builder()
                .organizationId(organizationId)
                .clientIdentifierSha256(UUID.randomUUID().toString().replace("-", "")
                        + UUID.randomUUID().toString().replace("-", ""))
                .serialNumber("C02TESTSERIAL")
                .expiresAt(A_DAY_ON)
                .build();
    }

    /**
     * A PENDING order of the account for the request.
     *
     * @param account the saved account
     * @param request the saved enrollment request
     * @return the unsaved order
     */
    public static AppleAcmeOrder anOrder(AppleAcmeAccount account, DeviceEnrollmentRequest request) {
        return AppleAcmeOrder.builder()
                .organizationId(account.getOrganizationId())
                .connectionId(account.getConnectionId())
                .accountId(account.getId())
                .enrollmentRequestId(request.getId())
                .clientIdentifierEncrypted("encrypted-client-identifier")
                .serialNumber(request.getSerialNumber())
                .challengeToken("challenge-token")
                .expiresAt(A_DAY_ON)
                .build();
    }

    /**
     * A nonce of the connection, unique per call.
     *
     * @param connection the saved connection
     * @param expiresAt  when the nonce stops being accepted
     * @return the unsaved nonce
     */
    public static AppleAcmeNonce aNonce(AppleConnection connection, Instant expiresAt) {
        return AppleAcmeNonce.builder()
                .organizationId(connection.getOrganizationId())
                .connectionId(connection.getId())
                .nonce(UUID.randomUUID().toString())
                .expiresAt(expiresAt)
                .build();
    }
}
