package com.korur.oba.apps.skills.dutyjournal.constant.service;

/**
 * Purpose:
 * Holds the log messages of the duty journal services. They carry ids, counts and the paging values of a list (page
 * and amount) only, never a text of an entry.
 *
 * Bigger picture:
 * The texts of an entry may repeat what a customer wrote, so they must never reach a log line. Kept final with a
 * private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author oba-agent-1
 * @since 2026-12-28
 * @updated 2026-12-29
 */
public final class DutyJournalServiceLogConstant {

    private DutyJournalServiceLogConstant() {
    }

    public static final String LATEST_ENTRIES_READING = "Reading the latest journal entries of duty {}";
    public static final String LATEST_ENTRIES_READ = "Read the latest journal entries of duty {}, entries: {}";
    public static final String ENTRIES_LISTING = "Listing the journal entries of duty {}, page {} with amount {}";
    public static final String ENTRIES_LISTED = "Listed the journal entries of duty {}, entries: {}";
    public static final String ENTRY_ADDING = "Adding a journal entry for agent run {}";
    public static final String ENTRY_STORED = "Stored journal entry {} of duty {} from agent run {}";
    public static final String ENTRY_ADDED = "Added a journal entry for agent run {}";
}
