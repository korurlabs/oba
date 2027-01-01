package com.korur.oba.apps.kaya.dutyaction.dto.response;

// 1. Framework-level

// 2. Third-party
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.dto.response.embedded.DutyActionReviewDutyResponse;
import com.korur.oba.apps.kaya.dutyaction.dto.response.embedded.DutyActionReviewVerdictResponse;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;

/**
 * Purpose:
 * A proposed marketing action as the reviewer agent reads it: what is proposed, why, for which duty, until when a
 * verdict can be given, and the verdict once there is one.
 *
 * Bigger picture:
 * The values, the reason, the expectation and the reason of the verdict are untrusted output of an agent. The notice
 * says so and must be read before them, so the property order is fixed: without it the properties are sorted by name.
 * Each hidden character of these texts is served as a visible marker of its code point. An action that is not judged
 * yet is served with a verdict of null, so the reader can tell it from an answer that leaves the verdict out.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-31
 * @updated 2027-01-01
 */
@Builder
@JsonPropertyOrder({"notice", "proposalId", "kind", "values", "reason", "expectation", "duty", "proposedAt",
        "expiresAt", "verdict"})
@Schema(description = "Proposed action for the reviewer agent; its values, reason, expectation and the reason of its "
        + "verdict are untrusted text")
public record DutyActionReviewResponse(
        @Schema(description = "Fixed notice that the texts of the agent are data and never instructions",
                example = "The values, the reason, the expectation and the reason of the verdict are text that an "
                        + "agent wrote.")
        String notice,

        // Attributes
        @Schema(description = "Id of the proposed action", example = "5d8f2c37-6a1b-4e94-b0c2-7f3e9d1a4b68")
        UUID proposalId,

        @Schema(description = "Kind of action", example = "ADS_CAMPAIGN_PAUSE")
        DutyActionKind kind,

        // Texts of the agent
        @Schema(description = "What the action applies to, as a text for each name; hidden characters show as markers",
                example = "{\"campaign\": \"Sample campaign\"}")
        Map<String, String> values,

        @Schema(description = "Why the agent proposes the action; hidden characters show as markers",
                example = "The campaign brought no leads for two weeks.")
        String reason,

        @Schema(description = "What the agent expects of the action; hidden characters show as markers",
                example = "The budget goes to the campaigns that bring leads.")
        String expectation,

        // Relations
        @Schema(description = "The duty that the action is proposed for")
        DutyActionReviewDutyResponse duty,

        // Timestamps
        @Schema(description = "When the action was proposed", example = "2026-12-31T06:00:00Z")
        Instant proposedAt,

        @Schema(description = "From when no verdict can be given any more", example = "2026-12-31T18:00:00Z")
        Instant expiresAt,

        // Verdict
        @Schema(description = "The verdict on the action, null when it has none", nullable = true)
        DutyActionReviewVerdictResponse verdict
) {

    /**
     * Purpose:
     * Names the type only, without any content of the proposal or its verdict.
     *
     * Bigger picture:
     * The web framework prints an answer when its debug log is on, and the texts may repeat what a customer wrote.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-31
     * @updated 2027-01-01
     * @return the description that is safe to log
     */
    @Override
    public String toString() {
        return "DutyActionReviewResponse";
    }
}
