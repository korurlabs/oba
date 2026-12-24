package com.korur.oba.shrine.device.dto.response.embedded;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

/**
 * One error a Mac reported for a command, by Apple's error domain and code. The Mac's descriptions are
 * left out: they are its own text and may name local paths or accounts.
 */
@Builder
@Schema(description = "An error the Mac reported for the command")
public record DeviceCommandErrorEmbeddedResponse(

        @Schema(description = "Error domain Apple names", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "MCMDMErrorDomain")
        String errorDomain,

        @Schema(description = "Error code within the domain", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "12021")
        long errorCode
) {
}
