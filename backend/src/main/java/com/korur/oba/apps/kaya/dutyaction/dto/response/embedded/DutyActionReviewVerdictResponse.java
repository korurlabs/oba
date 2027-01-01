package com.korur.oba.apps.kaya.dutyaction.dto.response.embedded;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;

// 4. Internal
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionDecision;

/**
 * Purpose:
 * The verdict on a proposed action, as the reviewer agent reads it back with the action.
 *
 * Bigger picture:
 * The reason is untrusted output of an agent, so each hidden character in it is served as a visible marker of its code
 * point.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
@Builder
@Schema(description = "The verdict on a proposed action; its reason is untrusted text")
public record DutyActionReviewVerdictResponse(
        @Schema(description = "What the reviewer decided", example = "REFUSED")
        DutyActionDecision decision,

        @Schema(description = "Why the reviewer decided so; hidden characters show as markers",
                example = "The campaign still brings in orders.")
        String reason,

        @Schema(description = "When the verdict was given", example = "2026-12-31T09:00:00Z")
        Instant decidedAt
) {

    /**
     * Purpose:
     * Names the type only, without any part of the verdict.
     *
     * Bigger picture:
     * The web framework prints an answer when its debug log is on, and the reason may repeat what a customer wrote.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2027-01-01
     * @updated 2027-01-01
     * @return the description that is safe to log
     */
    @Override
    public String toString() {
        return "DutyActionReviewVerdictResponse";
    }
}
