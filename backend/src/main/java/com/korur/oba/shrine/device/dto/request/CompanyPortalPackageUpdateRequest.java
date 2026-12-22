package com.korur.oba.shrine.device.dto.request;

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Builder;

// 4. Internal
import com.korur.oba.shrine.device.constant.DevicePackageConstant;

/**
 * Purpose:
 * Request payload to register the Company Portal package every enrolled Mac installs: the version, the HTTPS
 * address Microsoft serves it from, and the SHA-256 and size that pin the exact file.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 * @param bundleVersion    the Company Portal version the package installs
 * @param packageUrl       the HTTPS address the Macs download the package from
 * @param packageSha256    the lowercase hex SHA-256 of the whole package
 * @param packageSizeBytes the size of the package in bytes
 */
@Builder
@Schema(description = "Company Portal package registration request")
public record CompanyPortalPackageUpdateRequest(

        @Schema(description = "Company Portal version the package installs", requiredMode = Schema.RequiredMode.REQUIRED,
                maxLength = DevicePackageConstant.BUNDLE_VERSION_MAX, example = "5.2409.1")
        @NotBlank(message = DevicePackageConstant.BUNDLE_VERSION_REQUIRED_MESSAGE)
        @Size(max = DevicePackageConstant.BUNDLE_VERSION_MAX, message = DevicePackageConstant.BUNDLE_VERSION_SIZE_MESSAGE)
        String bundleVersion,

        @Schema(description = "HTTPS address the Macs download the package from",
                requiredMode = Schema.RequiredMode.REQUIRED, maxLength = DevicePackageConstant.PACKAGE_URL_MAX,
                example = "https://officecdnmac.microsoft.com/pr/CompanyPortal-Installer.pkg")
        @NotBlank(message = DevicePackageConstant.PACKAGE_URL_REQUIRED_MESSAGE)
        @Size(max = DevicePackageConstant.PACKAGE_URL_MAX, message = DevicePackageConstant.PACKAGE_URL_FORMAT_MESSAGE)
        @Pattern(regexp = DevicePackageConstant.PACKAGE_URL_REGEX,
                message = DevicePackageConstant.PACKAGE_URL_FORMAT_MESSAGE)
        String packageUrl,

        @Schema(description = "Lowercase hex SHA-256 of the whole package; a Mac refuses a file with another hash",
                requiredMode = Schema.RequiredMode.REQUIRED, pattern = DevicePackageConstant.PACKAGE_SHA256_REGEX)
        @NotBlank(message = DevicePackageConstant.PACKAGE_SHA256_FORMAT_MESSAGE)
        @Pattern(regexp = DevicePackageConstant.PACKAGE_SHA256_REGEX,
                message = DevicePackageConstant.PACKAGE_SHA256_FORMAT_MESSAGE)
        String packageSha256,

        @Schema(description = "Size of the package in bytes", requiredMode = Schema.RequiredMode.REQUIRED,
                example = "62914560")
        @Positive(message = DevicePackageConstant.PACKAGE_SIZE_MESSAGE)
        long packageSizeBytes
) {
}
