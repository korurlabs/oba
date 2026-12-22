package com.korur.oba.connect.inbox.constant.validator;

/**
 * Purpose:
 * Log and exception messages of checking an inbox notification before it is stored, and of checking
 * that a user may see it.
 *
 * Bigger picture:
 * A refusal before storing names the field that is wrong and, for a length, the actual and the
 * allowed length, so the producing app can be corrected. No message carries the subject or the path
 * itself, because they can hold text that only the recipients may read.
 * Kept final with a private constructor to prevent instantiation or extension.
 *
 * @docType STANDARD
 * @author Kadir Kara
 * @since 2026-12-21
 * @updated 2026-12-21
 */
public final class InboxNotificationValidatorLogConstant {

    private InboxNotificationValidatorLogConstant() {
        // Private constructor to prevent instantiation.
    }

    // --- Log messages ---
    public static final String CHECKING_NOTIFICATION =
            "Checking inbox notification: organizationId={}, app={}, kind={}";
    public static final String NOTIFICATION_CHECKED =
            "Checked inbox notification: organizationId={}, app={}, kind={}";
    public static final String CHECKING_REQUIRED_FIELDS =
            "Checking the required fields of the inbox notification";
    public static final String REQUIRED_FIELDS_CHECKED =
            "Checked the required fields of the inbox notification: recipients={}";
    public static final String CHECKING_SUBJECT = "Checking the subject of the inbox notification";
    public static final String SUBJECT_CHECKED =
            "Checked the subject of the inbox notification: length={}";
    public static final String CHECKING_PATH = "Checking the path of the inbox notification";
    public static final String PATH_CHECKED =
            "Checked the path of the inbox notification: length={}";
    public static final String NOTIFICATION_REFUSED =
            "Inbox notification refused: organizationId={}, app={}, kind={}, reason={}";
    public static final String CHECKING_VISIBILITY =
            "Checking that inbox notification {} is visible to the user";
    public static final String VISIBILITY_CHECKED =
            "Checked that inbox notification {} is visible to the user";
    public static final String CHECKING_NOTIFICATION_FOUND =
            "Checking that inbox notification {} was found";
    public static final String NOTIFICATION_FOUND = "Found inbox notification {}";
    public static final String NOTIFICATION_NOT_FOUND =
            "Inbox notification {} not found among those the user may see";

    // --- Exception messages ---
    public static final String MESSAGE_MISSING = "Inbox notification field %s is missing";
    public static final String MESSAGE_BLANK = "Inbox notification field %s is missing or blank";
    public static final String MESSAGE_TOO_LONG =
            "Inbox notification field %s has %d characters, at most %d are allowed";
    public static final String MESSAGE_PATH_MALFORMED =
            "Inbox notification field %s must start with a single slash, continue with at least"
                    + " one character and hold no backslash, whitespace or control character";

    // --- Field names ---
    public static final String FIELD_ORGANIZATION_ID = "organizationId";
    public static final String FIELD_APP = "app";
    public static final String FIELD_KIND = "kind";
    public static final String FIELD_RECIPIENT_IDS = "recipientIds";
    public static final String FIELD_SUBJECT = "subject";
    public static final String FIELD_PATH = "path";
}
