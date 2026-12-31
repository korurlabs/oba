package com.korur.oba.apps.skills.dutyjournal.constant;

/**
 * Purpose:
 * Holds the log messages written just before a new entry of a duty journal is refused. They carry the run, the error
 * code and a count only, never a text of the entry or a part of one.
 *
 * Bigger picture:
 * The texts of an entry may repeat what a customer wrote, so a refused text must not reach a log line either. Kept
 * final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-29
 * @updated 2026-12-29
 */
public final class DutyJournalExceptionLogConstant {

    private DutyJournalExceptionLogConstant() {
    }

    public static final String ENTRY_TEXT_NOT_STORABLE =
            "Journal entry of agent run {} has a text that is refused with {}";
    public static final String RUN_FULL = "Agent run {} has no room for another journal entry, entries: {}";
}
