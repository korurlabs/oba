package com.korur.oba.connect.cloudflare.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

// 3. Java SDK

// 4. Internal
import com.korur.oba.connect.cloudflare.constant.CloudflareConnectionConstant;

/**
 * The values of the organization's Cloudflare Access application that signs the posture requests, both
 * copied from Cloudflare Zero Trust.
 */
@Schema(description = "A new Cloudflare connection")
public record CloudflareConnectionCreateRequest(
        @NotBlank(message = CloudflareConnectionConstant.TEAM_DOMAIN_REQUIRED_MESSAGE)
        @Pattern(regexp = CloudflareConnectionConstant.TEAM_DOMAIN_PATTERN,
                message = CloudflareConnectionConstant.TEAM_DOMAIN_PATTERN_MESSAGE)
        @Schema(description = "Access team domain, lower case", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "korur.cloudflareaccess.com")
        String teamDomain,

        @NotBlank(message = CloudflareConnectionConstant.AUD_TAG_REQUIRED_MESSAGE)
        @Pattern(regexp = CloudflareConnectionConstant.AUD_TAG_PATTERN,
                message = CloudflareConnectionConstant.AUD_TAG_PATTERN_MESSAGE)
        @Schema(description = "AUD tag of the Access application in front of the posture API, 64 lower-case hex",
                requiredMode = Schema.RequiredMode.REQUIRED,
                example = "4714c1358e65fe4b408ad6d432a5f878f08194bdb4752441fd56faefa9b2b6f2")
        String audTag
) {
}
