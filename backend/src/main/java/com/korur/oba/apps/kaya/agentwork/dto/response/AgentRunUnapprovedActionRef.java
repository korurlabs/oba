package com.korur.oba.apps.kaya.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.Map;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.kaya.agentwork.enums.AgentRunUnapprovedActionOutcome;
import com.korur.oba.apps.kaya.dutyaction.enums.DutyActionKind;

/**
 * Purpose:
 * One action that a run of a duty proposed and that was refused or expired, as the brief of a duty run serves it.
 *
 * Bigger picture:
 * The values and both reasons are texts that an agent wrote. Each character that
 * {@link com.korur.oba.dojo.constant.CommonConstant#VISIBLE_TEXT_PATTERN} refuses is therefore served as a visible
 * marker of its code point, while the stored texts stay as they were sent.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2027-01-01
 * @updated 2027-01-01
 */
@Builder
@Schema(description = "Refused or expired action of a duty in the brief of a duty run")
public record AgentRunUnapprovedActionRef(
        @Schema(description = "ID of the proposal", example = "3f6c2b1e-8d4a-4f7e-9a21-5b7c0d9e1f23")
        UUID proposalId,
        @Schema(description = "When the action was proposed", example = "2026-12-31T09:15:00Z")
        Instant proposedAt,
        @Schema(description = "Kind of action", example = "ADS_CAMPAIGN_PAUSE")
        DutyActionKind kind,
        @Schema(description = "What the action applies to, as a text for each name; hidden characters show as markers",
                example = "{\"campaign\": \"Sample campaign\"}")
        Map<String, String> values,
        @Schema(description = "Why the agent proposed the action; hidden characters show as markers",
                example = "The sample campaign has no visitors.")
        String reason,
        @Schema(description = "Whether the action was refused or expired without a verdict", example = "REFUSED")
        AgentRunUnapprovedActionOutcome outcome,
        @Schema(description = "Why the reviewer refused the action, hidden characters show as markers; null for an "
                + "expired action", nullable = true, example = "The sample campaign started only yesterday.")
        String refusalReason,
        @Schema(description = "When the reviewer refused the action; null for an expired action", nullable = true,
                example = "2026-12-31T10:30:00Z")
        Instant decidedAt
) {

    /**
     * Purpose:
     * Names the type only, without any of the texts.
     *
     * Bigger picture:
     * A log line that prints a brief prints its entries too, and the texts may repeat what a customer wrote.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2027-01-01
     * @updated 2027-01-01
     * @return the description that is safe to log
     */
    @Override
    public String toString() {
        return "AgentRunUnapprovedActionRef";
    }
}
