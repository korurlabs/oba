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
 * Rows of the framework list, returned by GET /kazan/compliance/frameworks and built by
 * {@link com.korur.oba.apps.kazan.compliance.mapper.ComplianceFrameworkMapper#toListResponse}.
 * Frameworks have no single read or write, so there is no detail response. The
 * readiness is derived on every read from the requirements' applicability and the
 * outcomes of their linked controls.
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
@Schema(description = "Compliance framework list response")
public record ComplianceFrameworkListResponse(

        // Unique ID of the framework.
        @Schema(description = "Framework id", example = "1c2d3e4f-5a6b-4c7d-8e9f-0a1b2c3d4e5f")
        UUID id,

        // Unique key of the framework, used to look it up and to build requirement keys.
        @Schema(description = "Key, unique with case ignored", example = "ISO27001:2022")
        String key,

        // Name of the standard or law, shown in the framework list.
        @Schema(description = "Name", example = "ISO/IEC 27001")
        String name,

        // Edition of the framework, such as 2022.
        @Schema(description = "Version", example = "2022")
        String version,

        // Body that publishes the framework.
        @Schema(description = "Publisher", example = "ISO/IEC")
        String publisher,

        // Our own one-line summary of the framework; null when there is none.
        @Schema(description = "Our own one-line description", nullable = true,
                example = "Information security management systems: requirements and the Annex A reference controls.")
        String description,

        // How far the organization is with this framework, counted from its requirements.
        @Schema(description = "Readiness of the organization for the framework",
                example = "{\"requirementCount\": 93, \"applicableCount\": 88, \"notApplicableCount\": 5, "
                        + "\"implementedCount\": 40, \"partiallyImplementedCount\": 12, "
                        + "\"notImplementedCount\": 36, \"readinessPercentage\": 52}")
        ComplianceReadinessResponse readiness
) {
}
