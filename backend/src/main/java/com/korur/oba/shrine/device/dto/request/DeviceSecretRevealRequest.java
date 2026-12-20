package com.korur.oba.shrine.device.dto.request;

// 1. Framework-level
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal
import com.korur.oba.shrine.device.constant.DeviceSecretRevealConstant;

/**
 * Purpose:
 * Body of a secret reveal: why the OWNER needs the secret, kept in the audit log and sent to every
 * OWNER.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Schema(description = "Request to reveal a secret of a Mac")
public record DeviceSecretRevealRequest(

        @Schema(description = "Why the secret is needed", requiredMode = Schema.RequiredMode.REQUIRED,
                maxLength = DeviceSecretRevealConstant.REASON_MAX_LENGTH,
                example = "Ayse forgot her password and is locked out of her Mac")
        @NotBlank
        @Size(max = DeviceSecretRevealConstant.REASON_MAX_LENGTH)
        String reason
) {
}
