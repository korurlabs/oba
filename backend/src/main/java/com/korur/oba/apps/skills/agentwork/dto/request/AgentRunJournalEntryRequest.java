package com.korur.oba.apps.skills.agentwork.dto.request;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK

// 4. Internal

/**
 * Purpose:
 * Request payload a session sends to add one entry to the journal of its duty: what it saw, what it did and why.
 *
 * Bigger picture:
 * The record has no bean validation annotations on purpose. A failed bean validation logs the rejected value, and these
 * texts may repeat what a customer wrote. {@link com.korur.oba.apps.skills.dutyjournal.validator.DutyJournalValidator}
 * checks them instead: it logs no text, answers with an error code per text and counts characters as the column does.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 * @param observation what the agent saw
 * @param action      what the agent did
 * @param reason      why the agent did it
 */
@Schema(description = "Agent run journal entry request")
public record AgentRunJournalEntryRequest(

        @Schema(description = "What the agent saw, 1 to 2,000 characters, not only spaces or separators",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "The nightly import ended with two warnings.")
        String observation,

        @Schema(description = "What the agent did, 1 to 2,000 characters, not only spaces or separators",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "Read the import log, changed nothing.")
        String action,

        @Schema(description = "Why the agent did it, 1 to 2,000 characters, not only spaces or separators",
                requiredMode = Schema.RequiredMode.REQUIRED, example = "Both files are skipped on purpose.")
        String reason
) {

    /**
     * Purpose:
     * Names the type only, without any of the texts.
     *
     * Bigger picture:
     * Spring can print a request body in its debug log, and the texts may repeat what a customer wrote.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @return the description that is safe to log
     */
    @Override
    public String toString() {
        return "AgentRunJournalEntryRequest";
    }
}
