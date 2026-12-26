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
    NOT_CHANGE_FOUND("MAIL_NOT_002", "This can no longer be undone.", ExceptionCategory.NOT),
    NOT_ATTACHMENT_FOUND("MAIL_NOT_003", "The mail has no such file.", ExceptionCategory.NOT),
    NOT_INVITATION_FOUND("MAIL_NOT_004", "There is no invitation to answer.", ExceptionCategory.NOT),

    VAL_ATTACHMENT_TOO_LARGE("MAIL_VAL_001", "A file can be at most 25 MB.", ExceptionCategory.VAL),
    VAL_FOLDER_NOT_ALLOWED("MAIL_VAL_002", "Mail cannot be moved to this folder.", ExceptionCategory.VAL),
    VAL_SENDER_NOT_ALLOWED("MAIL_VAL_003", "You cannot send from this address.", ExceptionCategory.VAL),
    VAL_RECIPIENT_INVALID("MAIL_VAL_004", "Enter at least one recipient, and only valid email addresses.", ExceptionCategory.VAL),
    // The server refused the sender or the size; its reason is in the log only.
    VAL_MAIL_NOT_SENT("MAIL_VAL_005", "The mail server did not accept this mail. It was not sent.",
            ExceptionCategory.VAL),
    VAL_FILE_MISSING("MAIL_VAL_006", "A file is required.", ExceptionCategory.VAL),
    // MAIL_VAL_007 is not used: an address that cannot get the mail is no error, the answer to the request names it.
    VAL_PERIOD_INVALID("MAIL_VAL_012", "A calendar shows at most 8 days at once.", ExceptionCategory.VAL),
    VAL_RECIPIENTS_TOO_MANY("MAIL_VAL_013", "A mail goes to at most 50 addresses.", ExceptionCategory.VAL),
    VAL_SEND_ID_MISSING("MAIL_VAL_008", "A mail to send needs an id of its own.", ExceptionCategory.VAL),
    VAL_NO_MAIL_DOMAIN("MAIL_VAL_009", "Your organization has no mail domain yet.", ExceptionCategory.VAL),
    VAL_ALREADY_DELETED("MAIL_VAL_010", "This mail is already in the bin.", ExceptionCategory.VAL),
    VAL_FILES_BLOCKED("MAIL_VAL_011", "This mail was blocked, so its files cannot be opened.",
            ExceptionCategory.VAL),

    // Nothing was passed on yet, so the same request can be sent again.
    API_TRANSFERS_BUSY("MAIL_API_001", "Many files are being sent right now. Try again in a few seconds.",
            ExceptionCategory.API),

    // An address that was somebody else's before; an administrator decides what happens to the mail in it.
    INT_ACCOUNT_TAKEN("MAIL_INT_001", "The mailbox of this address belongs to somebody else.", ExceptionCategory.INT),
    INT_FILE_NOT_KEPT("MAIL_INT_002", "The file could not be saved. Try again later.", ExceptionCategory.INT),

    // Not "too late to undo", which would read as if the mail had gone out.
    STA_MAIL_NOT_RESTORED("MAIL_STA_001",
            "The mail was not sent, but it could not be put back as it was. Somebody moved or deleted it meanwhile.",
            ExceptionCategory.STA),

    // An API token carries no sign-in the mail server knows, so it can open no mailbox.
    SEC_SIGN_IN_REQUIRED("MAIL_SEC_001",
            "Mail opens only for someone who is signed in themselves.", ExceptionCategory.SEC),

    // The sign-in does not name the mailbox that belongs to this member of the organization.
    SEC_NO_MAILBOX("MAIL_SEC_002",
            "Your account has no mailbox yet. Ask an admin for help.", ExceptionCategory.SEC),

    UPS_MAIL_UNAVAILABLE("MAIL_UPS_001",
            "Mail is not available.", ExceptionCategory.UPS),
    // Not a failure to send: the mail server may have taken the mail before the connection broke.
    UPS_SENDING_UNCLEAR("MAIL_UPS_002",
            "It is not clear whether this mail was sent. Look in Sent first. Try again in two minutes "
                    + "if it is not there.",
            ExceptionCategory.UPS);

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
