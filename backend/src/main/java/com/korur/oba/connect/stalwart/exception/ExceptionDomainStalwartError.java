package com.korur.oba.connect.stalwart.exception;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for the Stalwart connect domain (STW).
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public enum ExceptionDomainStalwartError implements ExceptionDomainError {

    SEC_ACCESS_REFUSED("STW_SEC_001",
            "The mail server does not let you do this.", ExceptionCategory.SEC),

    NOT_MAILBOX_FOUND("STW_NOT_001",
            "You have no such mailbox.", ExceptionCategory.NOT),
    NOT_PAGE_START_FOUND("STW_NOT_002",
            "This list has changed. Load it again.", ExceptionCategory.NOT),
    NOT_FILE_FOUND("STW_NOT_003",
            "This file is no longer there.", ExceptionCategory.NOT),

    // The other reasons to refuse the files of a mail, a malformed id or type, are ruled out by the request itself.
    VAL_ATTACHMENTS_TOO_LARGE("STW_VAL_001",
            "The files of one mail can be at most 25 MB together.", ExceptionCategory.VAL),
    VAL_FILE_GONE("STW_VAL_002",
            "A file is no longer there. Attach it again.", ExceptionCategory.VAL),
    VAL_MAILBOX_FULL("STW_VAL_003",
            "Your mailbox is full. Delete some mail first.", ExceptionCategory.VAL),

    // The server counts what a user uploads and frees it again by itself.
    API_UPLOAD_LIMIT("STW_API_001",
            "You have uploaded a lot of files. Try again later.", ExceptionCategory.API),
    // Oba sends one file of a person at a time, so this takes another instance of it, or another mail program.
    API_UPLOAD_RUNNING("STW_API_002",
            "Another file is still being uploaded. Try again in a few seconds.", ExceptionCategory.API),
    API_TOO_MANY_REQUESTS("STW_API_003",
            "Your mailbox is busy. Try again in a few seconds.", ExceptionCategory.API),

    UPS_STALWART_UNAVAILABLE("STW_UPS_001",
            "The mail server could not be reached. Try again later.", ExceptionCategory.UPS);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainStalwartError(String code, String message, ExceptionCategory category) {
        this.code = code;
        this.message = message;
        this.category = category;
    }

    @Override
    public String getCode() {
        return code;
    }

    @Override
    public String getMessage() {
        return message;
    }

    @Override
    public ExceptionCategory getCategory() {
        return category;
    }
}
