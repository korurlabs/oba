package com.korur.oba.apps.skills.agentwork.dto.response;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;

// 3. Java SDK
import java.time.Instant;
import java.util.UUID;

// 4. Internal

/**
 * Purpose:
 * One entry of a duty's journal as the brief of a duty run serves it: which run wrote it, when, what that run saw, what
 * it did and why.
 *
 * Bigger picture:
 * The three texts come from an earlier session and may repeat what a stranger wrote. Each character that
 * {@link com.korur.oba.dojo.constant.CommonConstant#VISIBLE_TEXT_PATTERN} refuses is therefore served as a visible
 * marker of its code point, while the stored entry keeps the text as it was sent.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
@Builder
@Schema(description = "Entry of a duty's journal in the brief of a duty run")
public record AgentRunJournalEntryRef(
        @Schema(description = "ID of the run that wrote the entry", example = "3f6c2b1e-8d4a-4f7e-9a21-5b7c0d9e1f23")
        UUID runId,
        @Schema(description = "When the entry was written", example = "2026-12-28T09:15:00Z")
        Instant createdAt,
        @Schema(description = "What the run saw; a character refused as hidden shows as a marker of its code point",
                example = "The nightly import ended with two warnings.")
        String observation,
        @Schema(description = "What the run did; a character refused as hidden shows as a marker of its code point",
                example = "Read the import log, changed nothing.")
        String action,
        @Schema(description = "Why the run did it; a character refused as hidden shows as a marker of its code point",
                example = "Both files are skipped on purpose.")
        String reason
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
     * @since 2026-12-29
     * @updated 2026-12-29
     * @return the description that is safe to log
     */
    @Override
    public String toString() {
        return "AgentRunJournalEntryRef";
    }
}
