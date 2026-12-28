package com.korur.oba.apps.kaya.dutyjournal.constant;

/**
 * Purpose:
 * Holds the limit of the texts of a duty journal entry.
 *
 * Bigger picture:
 * The length equals the three text columns of kaya.duty_journal_entries, so a check on a text and the database refuse
 * the same lengths.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-28
 */
public final class DutyJournalConstant {

    private DutyJournalConstant() {
    }

    public static final int TEXT_MAX_LENGTH = 2000;
}
