package com.korur.oba.apps.skills.dutyjournal.dto.internal;

/**
 * Purpose:
 * Carries the three texts of a new journal entry together, exactly as the agent wrote them.
 *
 * Bigger picture:
 * The texts are not checked here: any of them can be missing, too long or not storable until the validator of the
 * journal has accepted them.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 * @param observation what the agent saw
 * @param action      what the agent did
 * @param reason      why the agent did it
 */
public record DutyJournalTextsInternal(String observation, String action, String reason) {

    /**
     * Purpose:
     * Names the type only, without any of the texts.
     *
     * Bigger picture:
     * The texts may repeat what a customer wrote, so they stay out of every log line that prints this record.
     *
     * @docType STANDARD
     * @author oba-agent-1
     * @since 2026-12-29
     * @updated 2026-12-29
     * @return the description that is safe to log
     */
    @Override
    public String toString() {
        return "DutyJournalTextsInternal";
    }
}
