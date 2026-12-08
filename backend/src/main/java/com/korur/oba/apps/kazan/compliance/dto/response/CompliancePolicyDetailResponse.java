package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.CompliancePolicyStatus;

/**
 * Purpose:
 * Returns one policy with its text, the controls it backs, who created and last saved
 * it, and the version an edit sends back.
 *
 * Bigger picture:
 * Returned by GET /kazan/compliance/policies/{policyId} and by every policy write, built by
 * {@link com.korur.oba.apps.kazan.compliance.mapper.CompliancePolicyMapper#toDetailResponse}.
 * The controls are shown by control number; the control IDs are sorted by their text
 * form, the order PostgreSQL gives UUIDs, so an edit screen that sends them back
 * unchanged sends an unchanged list. A user's names are null once that user is deleted.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-08
 * @updated 2026-12-08
 * @param id the policy ID
 * @param key the policy key, such as KPOL-07
 * @param number the number the key is built from
 * @param title the policy title
 * @param ownerRole the role accountable for the policy
 * @param body the policy text in Markdown
 * @param status draft, active or retired
 * @param reviewIntervalMonths the months between two reviews
 * @param lastReviewedOn the day of the last review, set only while active
 * @param nextReviewOn the day the next review is due, set only while active
 * @param retiredOn the day the policy was withdrawn, set only when retired
 * @param retiredReason why the policy was withdrawn, set only when retired
 * @param controls the controls the policy backs, by control number
 * @param controlIds the IDs of those controls, sorted, never null
 * @param createdById the ID of the creator, or null
 * @param createdByFirstName the first name of the creator, or null
 * @param createdByLastName the last name of the creator, or null
 * @param updatedById the ID of the last editor, or null
 * @param updatedByFirstName the first name of the last editor, or null
 * @param updatedByLastName the last name of the last editor, or null
 * @param createdAt when the policy was created
 * @param updatedAt when the policy was last changed
 * @param version the optimistic locking counter the next write sends back
 */
@Schema(description = "Policy detail response")
public record CompliancePolicyDetailResponse(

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

        // The role accountable for the policy.
        @Schema(description = "Owner, a role rather than a person", example = "CISO")
        String ownerRole,

        // The policy text in Markdown.
        @Schema(description = "Policy text, Markdown",
                example = "## Purpose\n\nThis policy sets how Acme protects the information it holds.")
        String body,

        // Draft, active or retired.
        @Schema(description = "Status", example = "ACTIVE")
        CompliancePolicyStatus status,

        // Months between two reviews.
        @Schema(description = "Months between two reviews, 1 to 36", example = "12")
        int reviewIntervalMonths,

        // The day of the last review, set only while active.
        @Schema(description = "Day of the last review; set only while ACTIVE", nullable = true,
                example = "2026-12-08")
        LocalDate lastReviewedOn,

        // The day the next review is due, set only while active.
        @Schema(description = "Day the next review is due; set only while ACTIVE", nullable = true,
                example = "2027-12-08")
        LocalDate nextReviewOn,

        // The day the policy was withdrawn, set only when retired.
        @Schema(description = "Day the policy was withdrawn; set only when RETIRED", nullable = true,
                example = "2027-03-01")
        LocalDate retiredOn,

        // Why the policy was withdrawn, set only when retired.
        @Schema(description = "Why the policy was withdrawn; set only when RETIRED", nullable = true,
                example = "Replaced by the combined access and identity policy.")
        String retiredReason,

        // The controls the policy backs, by control number.
        @Schema(description = "Controls the policy backs, by control number",
                example = "[{\"id\": \"6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c\", \"key\": \"KCTL-82\", \"name\": "
                        + "\"Information security policies\", \"outcome\": \"PASS\"}]")
        List<ComplianceRequirementControlResponse> controls,

        // The policy's full control set, sorted, never null; sent back as the update's controlIds.
        @Schema(description = "IDs of every control the policy backs, sorted; empty when none",
                example = "[\"6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c\"]")
        List<UUID> controlIds,

        // The ID of the creator, or null.
        @Schema(description = "User id of the member who created it", nullable = true,
                example = "7b8c9d0e-1f2a-4b3c-8d4e-5f6a7b8c9d0e")
        UUID createdById,

        // The first name of the creator, or null once that user is deleted.
        @Schema(description = "First name of the member who created it", nullable = true, example = "Ada")
        String createdByFirstName,

        // The last name of the creator, or null once that user is deleted.
        @Schema(description = "Last name of the member who created it", nullable = true, example = "Lovelace")
        String createdByLastName,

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
        Instant updatedAt,

        // The optimistic locking counter the client sends back with its next write.
        @Schema(description = "Version to send with the next change", example = "3")
        long version
) {
}
