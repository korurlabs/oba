package com.korur.oba.apps.mail.exception;

// 4. Internal
import com.korur.oba.dojo.exception.enums.ExceptionCategory;
import com.korur.oba.dojo.exception.enums.ExceptionDomainError;

/**
 * Domain-specific error codes for the Mail app (MAIL).
 *
 * The web app matches on the codes, so an existing one is never renumbered.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public enum ExceptionDomainMailError implements ExceptionDomainError {

    // Also the answer for a mail in a mailbox the user may not open, so an id reveals nothing.
    NOT_MAIL_FOUND("MAIL_NOT_001", "Mail not found.", ExceptionCategory.NOT),
    // 002 is kept for a change that can no longer be undone, which the web app already knows by this code.
    NOT_ATTACHMENT_FOUND("MAIL_NOT_003", "The mail has no such file.", ExceptionCategory.NOT),

    VAL_ATTACHMENT_TOO_LARGE("MAIL_VAL_001", "A file can be at most 25 MB.", ExceptionCategory.VAL),

    // An API token carries no sign-in the mail server knows, so it can open no mailbox.
    SEC_SIGN_IN_REQUIRED("MAIL_SEC_001",
            "Mail opens only for someone who is signed in themselves.", ExceptionCategory.SEC),

    // The sign-in does not name the mailbox that belongs to this member of the organization.
    SEC_NO_MAILBOX("MAIL_SEC_002",
            "Your account has no mailbox yet. Ask an admin for help.", ExceptionCategory.SEC),

    UPS_MAIL_UNAVAILABLE("MAIL_UPS_001",
            "Mail is not available.", ExceptionCategory.UPS);

    private final String code;
    private final String message;
    private final ExceptionCategory category;

    ExceptionDomainMailError(String code, String message, ExceptionCategory category) {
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
