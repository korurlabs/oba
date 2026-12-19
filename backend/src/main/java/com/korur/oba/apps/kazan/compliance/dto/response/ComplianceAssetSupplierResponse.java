package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Returns the Otak supplier that provides an asset, or one supplier the asset supplier picker offers.
 *
 * Bigger picture:
 * Part of {@link ComplianceAssetListResponse} and {@link ComplianceAssetDetailResponse}, and the element of
 * GET /kazan/compliance/assets/supplier-candidates. Otak owns the supplier, so the id is the Otak relation id and
 * the name is read from Otak on every read; a renamed supplier shows its new name at once.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 * @param id the id of the supplier relation in Otak
 * @param name the name of the supplier in Otak
 */
@Schema(description = "Supplier of an asset, a supplier relation in Otak")
public record ComplianceAssetSupplierResponse(

        // The id of the supplier relation in Otak.
        @Schema(description = "Otak relation id of the supplier", example = "3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f")
        UUID id,

        // The name of the supplier in Otak.
        @Schema(description = "Supplier name", example = "Microsoft")
        String name
) {
}
