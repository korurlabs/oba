package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * Returns the member who owns a policy.
 *
 * Bigger picture:
 * Part of {@link CompliancePolicyListResponse} and {@link CompliancePolicyDetailResponse}, with the same fields as
 * {@link ComplianceAssetOwnerResponse} and {@link ComplianceRiskOwnerResponse}, so a client shows the owner of a
 * policy, an asset and a risk the same way. The id is the policy's own owner id; the names come from the identity
 * domain when the response is built, so they are null once the user is gone, while the id stays on the policy until
 * an administrator names another owner.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-19
 * @updated 2026-12-19
 * @param id the user id of the owner
 * @param firstName the first name, or null
 * @param lastName the last name, or null
 */
@Schema(description = "Policy owner")
public record CompliancePolicyOwnerResponse(

        // The user id of the owner.
        @Schema(description = "User id", example = "0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b")
        UUID id,

        // The first name, or null once the user is gone.
        @Schema(description = "First name", nullable = true, example = "Ada")
        String firstName,

        // The last name, or null once the user is gone.
        @Schema(description = "Last name", nullable = true, example = "Lovelace")
        String lastName
) {
}
