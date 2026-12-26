package com.korur.oba.connect.stalwart.constant.client;

/**
 * Log messages of the files that go to and come from Stalwart. They name ids and statuses, never a file name.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class StalwartFileClientLogConstant {

    private StalwartFileClientLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String FILE_OPENING = "Opening file {} of mailbox {}";
    public static final String FILE_OPENED = "Opened file {} of mailbox {}";
    public static final String FILE_REFUSED = "Stalwart did not give file {} of mailbox {}: status={}";
    public static final String FILE_UNREACHABLE = "Stalwart could not be reached for file {} of mailbox {}: cause={}";
    public static final String FILE_UPLOADING = "Uploading a file to mailbox {}";
    public static final String FILE_UPLOADED = "Uploaded file {} to mailbox {}";
    public static final String UPLOAD_LIMIT_REACHED = "Mailbox {} has uploaded too much for now";
    public static final String UPLOAD_RUNNING = "Another file is on its way to mailbox {} already";
    public static final String UPLOAD_REFUSED = "Stalwart did not take a file for mailbox {}: cause={}";
    public static final String ANSWER_WITHOUT_ID = "an answer without an id";
}
