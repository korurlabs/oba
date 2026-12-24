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
 * Request payload to register an app every enrolled Mac must have: its bundle identifier, name and version,
 * the HTTPS address its package is served from, and the SHA-256 and size that pin the exact file.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Builder
@Schema(description = "Required app registration request")
public record DevicePackageUpdateRequest(

        @Schema(description = "Bundle identifier of the app; a second registration under it replaces the first",
                requiredMode = Schema.RequiredMode.REQUIRED, maxLength = DevicePackageConstant.IDENTIFIER_MAX,
                example = "com.example.app")
        @NotBlank(message = DevicePackageConstant.IDENTIFIER_FORMAT_MESSAGE)
        @Size(max = DevicePackageConstant.IDENTIFIER_MAX, message = DevicePackageConstant.IDENTIFIER_FORMAT_MESSAGE)
        @Pattern(regexp = DevicePackageConstant.IDENTIFIER_REGEX,
                message = DevicePackageConstant.IDENTIFIER_FORMAT_MESSAGE)
        String identifier,

        @Schema(description = "Name the app is shown under", requiredMode = Schema.RequiredMode.REQUIRED,
                maxLength = DevicePackageConstant.DISPLAY_NAME_MAX, example = "Example App")
        @NotBlank(message = DevicePackageConstant.DISPLAY_NAME_REQUIRED_MESSAGE)
        @Size(max = DevicePackageConstant.DISPLAY_NAME_MAX, message = DevicePackageConstant.DISPLAY_NAME_SIZE_MESSAGE)
        String displayName,

        @Schema(description = "Version as the Mac reports it: the short version (CFBundleShortVersionString), or"
                + " the build version when the app has none. A higher value, such as a build number, sends the"
                + " package again after every retry interval; a lower one counts any listed version as installed",
                requiredMode = Schema.RequiredMode.REQUIRED,
                maxLength = DevicePackageConstant.BUNDLE_VERSION_MAX, example = "5.2409.1")
        @NotBlank(message = DevicePackageConstant.BUNDLE_VERSION_REQUIRED_MESSAGE)
        @Size(max = DevicePackageConstant.BUNDLE_VERSION_MAX, message = DevicePackageConstant.BUNDLE_VERSION_SIZE_MESSAGE)
        String bundleVersion,

        @Schema(description = "HTTPS address the Macs download the package from",
                requiredMode = Schema.RequiredMode.REQUIRED, maxLength = DevicePackageConstant.PACKAGE_URL_MAX,
                example = "https://downloads.example.com/app.pkg")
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
