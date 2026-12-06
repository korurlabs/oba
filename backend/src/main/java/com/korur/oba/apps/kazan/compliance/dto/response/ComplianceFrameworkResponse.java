package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Describes one compliance framework together with the organization's readiness
 * for it.
 *
 * Bigger picture:
 * Rows of the framework list; the readiness is derived on every read from the
 * requirements' applicability and the outcomes of their linked controls.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-06
 * @updated 2026-12-06
 * @param id the framework ID
 * @param key the key, unique with case ignored
 * @param name the display name
 * @param version the published edition
 * @param publisher the body that publishes the framework
 * @param description our own one-line description, never text of the framework
 * @param readiness the readiness of the organization for the framework
 */
@Schema(description = "Compliance framework response")
public record ComplianceFrameworkResponse(

        @Schema(description = "Framework id", example = "1c2d3e4f-5a6b-4c7d-8e9f-0a1b2c3d4e5f")
        UUID id,

        @Schema(description = "Key, unique with case ignored", example = "ISO27001:2022")
        String key,

        @Schema(description = "Name", example = "ISO/IEC 27001")
        String name,

        @Schema(description = "Version", example = "2022")
        String version,

        @Schema(description = "Publisher", example = "ISO/IEC")
        String publisher,

        @Schema(description = "Our own one-line description", nullable = true,
                example = "Information security management systems: requirements and the Annex A reference controls.")
        String description,

        @Schema(description = "Readiness of the organization for the framework")
        ComplianceReadinessResponse readiness
) {
}
