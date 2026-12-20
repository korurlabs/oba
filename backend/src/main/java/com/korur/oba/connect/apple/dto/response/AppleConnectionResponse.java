package com.korur.oba.connect.apple.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal
import com.korur.oba.connect.apple.enums.AppleConnectionStatus;

/**
 * Response payload for an organization's Apple connection: its state and the expiry of every credential
 * it holds, so an admin sees what to renew and when. It never holds a private key, a certificate body or
 * the server token; the Apple Business certificate is a download of its own.
 */
@Builder
@Schema(description = "Apple connection response")
public record AppleConnectionResponse(
        @Schema(description = "Connection id", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        UUID id,

        @Schema(description = "PENDING until the Apple Business server token and the push certificate are both "
                + "stored, CONNECTED after, FAILING when a later check found an expired or refused value",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "PENDING")
        AppleConnectionStatus status,

        @Schema(description = "Error code of the latest failed check; null after a success", nullable = true,
                example = "APL_UPS_001")
        String lastError,

        @Schema(description = "Last successful check; null before the first one", nullable = true,
                example = "2026-12-20T04:30:00Z")
        Instant lastVerifiedAt,

        @Schema(description = "Expiry of the device CA certificate that issues the Macs' identities",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2046-12-20T09:30:00Z")
        Instant deviceCaNotAfter,

        @Schema(description = "Expiry of the certificate that signs the profiles sent to the Macs",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2031-12-20T09:30:00Z")
        Instant profileSigningNotAfter,

        @Schema(description = "Expiry of the certificate the Macs encrypt their FileVault recovery keys to",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2046-12-20T09:30:00Z")
        Instant filevaultEscrowNotAfter,

        @Schema(description = "Expiry of the public certificate uploaded to Apple Business",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "2031-12-20T09:30:00Z")
        Instant abmCertificateNotAfter,

        @Schema(description = "Expiry of the Apple Business server token; null until one is uploaded",
                nullable = true, example = "2027-12-20T09:30:00Z")
        Instant abmTokenNotAfter,

        @Schema(description = "Expiry of the push certificate; null until one is uploaded", nullable = true,
                example = "2027-12-20T09:30:00Z")
        Instant apnsCertificateNotAfter,

        @Schema(description = "Push topic read from the push certificate; null until one is uploaded",
                nullable = true, example = "com.apple.mgmt.External.5e6f7a8b-9c0d-4e1f-8a2b-3c4d5e6f7a8b")
        String apnsTopic,

        @Schema(description = "True while a push certificate request was downloaded and its certificate is not "
                + "uploaded yet", requiredMode = Schema.RequiredMode.REQUIRED, example = "false")
        boolean apnsRenewalPending,

        @Schema(description = "Creation timestamp", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2026-12-20T09:30:00Z")
        Instant createdAt,

        @Schema(description = "Last update timestamp", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "2026-12-20T09:30:00Z")
        Instant updatedAt
) {
}
