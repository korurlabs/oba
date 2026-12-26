package com.korur.oba.apps.mail.constant;

/**
 * Log messages written before the Mail app refuses a request. They name ids only, never an address or a subject.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-26
 */
public final class MailboxExceptionLogConstant {

    private MailboxExceptionLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String MAIL_NOT_CONFIGURED = "Mail is not available: no mail server is set";
    public static final String SIGN_IN_REQUIRED = "Mail was asked for without the user's own sign-in";
    public static final String MAILBOX_NOT_OPEN = "The user has no mailbox {}";
    public static final String MAIL_NOT_FOUND = "The user has no mail {}";
    public static final String INVITATION_UNREADABLE = "Mail {} is shown without its invitation: cause={}";
    public static final String CALENDAR_UNREADABLE =
            "The invitation in mail {} is shown without whether the user is free: cause={}";
    public static final String ACCOUNT_OF_ANOTHER_USER =
            "User {} has the address of mail account {}, which was opened for somebody else; it is left alone";
    public static final String NO_DOMAIN = "The organization has no mail domain";
    public static final String NOT_MANAGED = "Mail accounts are not managed here: the key is missing";
    public static final String EVENT_UNSUPPORTED = "Outbox event {} is nothing for the mail server: type={}";
    public static final String PERIOD_REFUSED = "No calendar shows the period from {} to {}";
    public static final String ATTACHMENT_NOT_FOUND = "Mail {} has no such file";
    public static final String UNDO_TOKEN_UNREADABLE = "An undo token could not be read: cause={}";
    public static final String FOLDER_MISSING = "The mail server has no folder for the role {} and creates none";
    public static final String CHANGE_NOT_FOUND = "A change of mail {} can no longer be undone";
    public static final String FOLDER_NOT_ALLOWED = "Mail cannot be moved to {}";
    public static final String SENDER_NOT_ALLOWED = "The user may not send from {}";
    public static final String REPLY_SENDER_GONE = "Mail {} is from an address the user no longer has";
    public static final String RECIPIENT_INVALID = "A mail to send has no recipient, or one that is no address";
    public static final String RECIPIENTS_TOO_MANY = "A mail has {} recipients, more than {}";
    public static final String MAIL_NOT_SENT = "The mail server did not take mail {} to send";
    public static final String RECIPIENT_OUTSIDE = "The mail server does not send to {} recipients of mail {}: outside";
    public static final String RECIPIENT_REFUSED = "The mail server refused {} recipients of mail {}";
    public static final String SEND_LIMIT_REACHED = "Mail {} was not sent: its sender reached the limit of an hour";
    public static final String SENDING_UNCLEAR = "It is not known whether the mail server took mail {}";
    public static final String TRANSFER_REFUSED = "Mailbox {} got no turn to pass a file on";
    public static final String TRANSFER_INTERRUPTED = "Mailbox {} stopped waiting for its turn: Oba is shutting down";
    public static final String SENDING_IN_HAND = "Mail {} is being sent by another request";
    public static final String SENDING_UNSETTLED = "An earlier request may still be sending mail {}";
    public static final String COPY_NOT_DISCARDED =
            "The copy of the unsent mail {} stays where it is: cause={}";
    public static final String SENDING_UNREAD = "Mail {} was sent, but its sending could not be read: cause={}";
    public static final String SEND_ID_MISSING = "A mail to send came without an id of its own";
    public static final String DRAFT_NOT_FOUND = "The user has no draft {}";
    public static final String CANCEL_FAILED = "Submission {} was not called back and may go out: cause={}";
    public static final String FOLLOW_UP_NOT_NEEDED = "A mail was sent, and mail {} is gone already";
    public static final String FOLLOW_UP_FAILED = "A mail was sent, but mail {} was not updated for it: cause={}";
    public static final String ANSWERED_MAIL_GONE = "An invitation was answered, and its mail {} is gone already";
    public static final String ANSWERED_MAIL_NOT_MARKED =
            "An invitation was answered, but its mail {} was not marked: cause={}";
    public static final String SENDING_NOT_CANCELED = "Submission {} had already left";
    public static final String MAIL_NOT_RESTORED = "Mail {} could not be put back: submission={}";
    public static final String CHANGE_NOT_UNDONE = "A change was not undone completely: submission={}";
    public static final String FILE_NOT_KEPT = "The disk did not take a file of a mail";
    public static final String FILE_NOT_REMOVED = "The copy {} of a file of a mail stays on the disk";
    public static final String FILE_BROKE_OFF = "The mail server broke off in the middle of a file";
    public static final String FILE_MISSING = "Refused an upload without a file";
    public static final String ATTACHMENT_TOO_LARGE = "A file of {} bytes is over the limit of {}";
    public static final String MEMBER_UNKNOWN = "Mail was asked for by a request without a checked member";
    public static final String ALREADY_DELETED = "Mail {} is in the bin already";
    public static final String FILES_BLOCKED = "A file of the blocked mail {} was asked for";
    public static final String MAILBOX_SHUT = "The mail server knows the sign-in, but the mailbox is shut";
    public static final String MAILBOX_NOT_OWN =
            "The sign-in does not name the mailbox of the member: hasMailbox={}, claimSet={}";
    public static final String PAGE_START_ELSEWHERE = "Mail {} is not in the mailbox of view {}";
    public static final String INVITATION_MAILS_UNREAD =
            "The events are shown without the mails of their invitations";
    public static final String ANSWER_UNKNOWN = "An undo holds an answer that Oba never gave";
    public static final String INVITATION_NOT_FOUND = "The mail or the calendar has no invitation to answer: {}";
}
