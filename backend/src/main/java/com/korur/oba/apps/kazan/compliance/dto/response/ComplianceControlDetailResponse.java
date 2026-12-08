package com.korur.oba.apps.kazan.compliance.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.time.Instant;
import java.util.List;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlCategory;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlOutcome;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceControlStatus;

/**
 * Purpose:
 * Shapes one control of an organization with everything its edit form needs: the
 * fields of the list row ({@link ComplianceControlListResponse}), the version, the
 * IDs of every requirement it serves and the IDs of every asset it protects.
 *
 * Bigger picture:
 * Returned by GET /kazan/compliance/controls/{controlId}, POST /kazan/compliance/controls,
 * PUT /kazan/compliance/controls/{controlId}, PUT /kazan/compliance/controls/{controlId}/outcome
 * and PUT /kazan/compliance/controls/{controlId}/status, built by
 * {@link com.korur.oba.apps.kazan.compliance.mapper.ComplianceControlMapper#toDetailResponse}.
 * An edit screen loads this first and sends the version, the requirement IDs and the asset IDs back
 * with its update ({@link com.korur.oba.apps.kazan.compliance.dto.request.ComplianceControlUpdateRequest}),
 * so a write against a control that changed since is refused instead of overwriting
 * the newer change, and the links the client did not touch stay as they are.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-05
 * @updated 2026-12-06
 * @param id control ID
 * @param key key, unique in the organization and never reused
 * @param number number within the organization, from 1
 * @param name control name
 * @param description what the control covers; may be null
 * @param expected what a passing answer looks like
 * @param weight share of the control in the score, 1 to 100
 * @param category category; null for an uncategorized control
 * @param outcome current outcome
 * @param status workflow status
 * @param requirementIds IDs of every requirement the control serves, of every framework, sorted; empty when none
 * @param assetIds IDs of every asset the control protects, sorted; empty when none
 * @param version the version to send with the next write of the control
 * @param updatedAt last update timestamp
 */
@Schema(description = "Control detail response")
public record ComplianceControlDetailResponse(

        // Identity of the control in every later request.
        @Schema(description = "Control id", example = "6f7a8b9c-0d1e-4f2a-8b3c-4d5e6f7a8b9c")
        UUID id,

        // Key such as KCTL-23, fixed at creation.
        @Schema(description = "Key, unique in the organization and never reused", example = "KCTL-23")
        String key,

        // Number within the organization, the digits of the key.
        @Schema(description = "Number within the organization, from 1", example = "23")
        int number,

        // Name the members know the control by.
        @Schema(description = "Control name", example = "Multi-factor sign-in for every account")
        String name,

        // Optional detail on what the control covers.
        @Schema(description = "What the control covers", nullable = true,
                example = "Every user and admin account signs in with a second factor.")
        String description,

        // What a passing answer looks like.
        @Schema(description = "Expected state of a passing control",
                example = "No account can sign in with a password alone.")
        String expected,

        // Share of the control in the score.
        @Schema(description = "Weight in the score, 1 to 100", example = "10")
        int weight,

        // Null for an uncategorized control.
        @Schema(description = "Category; null for an uncategorized control", nullable = true, example = "IDENTITY")
        ComplianceControlCategory category,

        // Result of the last check, which feeds the score.
        @Schema(description = "Current outcome", example = "PASS")
        ComplianceControlOutcome outcome,

        // Workflow progress, kept out of the score.
        @Schema(description = "Workflow status", example = "DONE")
        ComplianceControlStatus status,

        // The control's full link set over every framework, sorted, never null. Clients send it back unchanged on
        // update unless they edit links, because the update replaces the links with exactly this list.
        @Schema(description = "IDs of every requirement the control serves, of every framework, sorted; empty when "
                + "none", example = "[\"5c2d1e0f-3a4b-4c5d-8e9f-0a1b2c3d4e5f\", \"7e8f9a0b-1c2d-4e3f-9a4b-5c6d7e8f9a0b\"]")
        List<UUID> requirementIds,

        // The control's full asset set, sorted, never null. Clients send it back unchanged on update unless they
        // edit asset links, because the update replaces the asset links with exactly this list.
        @Schema(description = "IDs of every asset the control protects, sorted; empty when none",
                example = "[\"3c4d5e6f-7a8b-4c9d-8e0f-1a2b3c4d5e6f\"]")
        List<UUID> assetIds,

        // The optimistic locking counter the client sends back with its next write.
        @Schema(description = "Version to send with the next change", example = "3")
        long version,

        // When the control was last written.
        @Schema(description = "Last update timestamp", example = "2026-11-25T09:30:00Z")
        Instant updatedAt
) {
}
