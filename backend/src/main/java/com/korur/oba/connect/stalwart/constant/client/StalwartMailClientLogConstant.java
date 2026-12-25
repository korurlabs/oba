package com.korur.oba.connect.stalwart.constant.client;

/**
 * Log messages of reading mail on Stalwart. They name ids and counts only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class StalwartMailClientLogConstant {

    private StalwartMailClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String FOLDERS_LISTING = "Listing the folders of mailbox {}";
    public static final String FOLDERS_LISTED = "Listed {} folders of mailbox {}";
    public static final String MAILS_LISTING = "Listing the mails of folder {} in mailbox {}";
    public static final String MAILS_LISTED = "Listed {} mails of mailbox {}";
    public static final String MAIL_READING = "Reading mail {} of mailbox {}";
    public static final String MAIL_READ = "Read mail {}: found={}";
    public static final String TEXTS_READING = "Reading the text of mail {} of mailbox {}";
    public static final String TEXTS_READ = "Read the text of mail {}: parts={}";
    public static final String SUBJECTS_FINDING = "Finding the mails of {} subjects in mailbox {}";
    public static final String SUBJECTS_FOUND = "Found {} mails by their subject in mailbox {}";
}
