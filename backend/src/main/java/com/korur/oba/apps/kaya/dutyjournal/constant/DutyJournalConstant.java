package com.korur.oba.apps.kaya.dutyjournal.constant;

/**
 * Purpose:
 * Holds the limits of a duty journal: the length and the characters of the texts of an entry, and the number of
 * entries one agent run may add.
 *
 * Bigger picture:
 * The length equals the three text columns of kaya.duty_journal_entries, and the pattern leaves out what those columns
 * can not hold, so a check on a text refuses what the database would refuse or store changed. The number of entries
 * has no counterpart in the database: only the check before an entry is stored keeps a run within it.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-29
 */
public final class DutyJournalConstant {

    private DutyJournalConstant() {
    }

    public static final int TEXT_MAX_LENGTH = 2000;
    public static final int MAX_ENTRIES_PER_RUN = 20;

    // Every character the database can store as given: PostgreSQL refuses a NUL, and an unpaired surrogate would be
    // stored as a question mark. CommonConstant.VISIBLE_TEXT_PATTERN is not used, because it also refuses an emoji
    // with a variation selector, and an entry must keep what the agent wrote. So a stored text can hold characters
    // its reader does not see. One character class without a group, so a long text can not overflow the stack.
    public static final String STORABLE_TEXT_PATTERN = "[^\\x00\\p{Cs}]*";
}
