package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.shrine.organization.enums.OrganizationMemberPosition;

/**
 * Purpose:
 * Returns one policy as a row of the policy register: its key, title, owner and last
 * change.
 *
 * Bigger picture:
 * Returned by GET /kazan/compliance/policies, built by
 * {@link com.korur.oba.apps.kazan.compliance.mapper.CompliancePolicyMapper#toListResponse}.
 * A row carries no text, no controls and no version: a policy text runs up to 100000
 * characters, so the register stays small and the text is read only when one policy is
 * opened through its {@link CompliancePolicyDetailResponse}. The editor's names are null
 * once that user is deleted, so a deleted user never breaks the read.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-19
 * @param id the policy ID
 * @param key the policy key, such as KPOL-07
 * @param number the number the key is built from
 * @param title the policy title
 * @param owner the member accountable for the policy
 * @param ownerPositions the positions the owner holds in the organization, in the order of the position list;
 *        empty when none is set
 * @param updatedById the ID of the last editor, or null
 * @param updatedByFirstName the first name of the last editor, or null
 * @param updatedByLastName the last name of the last editor, or null
 * @param createdAt when the policy was created
 * @param updatedAt when the policy was last changed
 */
@Schema(description = "Policy list response")
public record CompliancePolicyListResponse(

        // The policy ID.
        @Schema(description = "Policy id", example = "2b3c4d5e-6f7a-4b8c-9d0e-1f2a3b4c5d6e")
        UUID id,

        // The policy key, such as KPOL-07.
        @Schema(description = "Key, unique in the organization and never reused", example = "KPOL-07")
        String key,

        // The number the key is built from.
        @Schema(description = "Number within the organization, from 1", example = "7")
        int number,

        // The policy title.
        @Schema(description = "Title", example = "Information security policy")
        String title,

        // The member accountable for the policy; the id is kept when that member left, the names are then null.
        @Schema(description = "Owner, a member of the organization")
        CompliancePolicyOwnerResponse owner,

        // The positions the owner holds in the organization, read from the owner's membership on every read.
        @Schema(description = "Positions the owner holds in the organization, in the order of the position list; "
                + "empty when none is set", nullable = false, example = "[\"CISO\"]")
        List<OrganizationMemberPosition> ownerPositions,

        // The ID of the last editor, or null.
        @Schema(description = "User id of the member who last saved it", nullable = true,
                example = "0e1f2a3b-4c5d-4e6f-9a7b-8c9d0e1f2a3b")
        UUID updatedById,

        // The first name of the last editor, or null once that user is deleted.
        @Schema(description = "First name of the member who last saved it", nullable = true, example = "Ada")
        String updatedByFirstName,

        // The last name of the last editor, or null once that user is deleted.
        @Schema(description = "Last name of the member who last saved it", nullable = true, example = "Lovelace")
        String updatedByLastName,

        // When the policy was created.
        @Schema(description = "Creation time (UTC)", example = "2026-12-08T08:15:00Z")
        Instant createdAt,

        // When the policy was last changed.
        @Schema(description = "Last update time (UTC)", example = "2026-12-08T09:02:00Z")
        Instant updatedAt
) {
}
