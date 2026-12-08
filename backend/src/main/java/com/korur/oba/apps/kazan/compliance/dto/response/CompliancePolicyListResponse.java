package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.CompliancePolicyStatus;

/**
 * Purpose:
 * Returns one policy as a row of the policy register: its key, title, owner, status
 * and review dates.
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
 * @updated 2026-12-08
 * @param id the policy ID
 * @param key the policy key, such as KPOL-07
 * @param number the number the key is built from
 * @param title the policy title
 * @param ownerRole the role accountable for the policy
 * @param status draft, active or retired
 * @param reviewIntervalMonths the months between two reviews
 * @param lastReviewedOn the day of the last review, set only while active
 * @param nextReviewOn the day the next review is due, set only while active
 * @param retiredOn the day the policy was withdrawn, set only when retired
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

        // The role accountable for the policy.
        @Schema(description = "Owner, a role rather than a person", example = "CISO")
        String ownerRole,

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
