package com.korur.oba.apps.mail.constant.service;

/**
 * Log messages of the Mail app's services and helpers. They name ids and counts only: never an address, a subject
 * or a word of a mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class MailboxServiceLogConstant {

    private MailboxServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String MAILBOXES_OPENING = "Opening the user's mailboxes";
    public static final String MAILBOXES_OPENED = "Opened the user's mailboxes: {}";
    public static final String COUNTS_READING = "Reading the mail counts";
    public static final String COUNTS_READ = "Read the mail counts: folders={}";
    public static final String MAILS_LISTING = "Listing mail: view={}";
    public static final String MAILS_LISTED = "Listed mail: view={}, mails={}";
    public static final String MAIL_FINDING = "Finding mail {}";
    public static final String MAIL_FOUND = "Found mail {}: folder={}";
    public static final String MAIL_LOCATING = "Locating mail {}";
    public static final String MAIL_LOCATED = "Located mail {}: mailbox={}";
    public static final String DRAFT_FINDING = "Finding draft {}";
    public static final String DRAFT_FOUND = "Looked for draft {}: found={}";
    public static final String FOLDER_FINDING = "Finding the folder {} of mailbox {}";
    public static final String FOLDER_FOUND = "Found the folder {} of mailbox {}";
    public static final String MAIL_CHANGING = "Changing mail {}";
    public static final String MAIL_CHANGED = "Changed mail {}";
    public static final String MAIL_CHECKING = "Checking whether mail {} can be put back";
    public static final String MAIL_CHECKED = "Mail {} can be put back";
    public static final String MAIL_RESTORING = "Putting mail {} back";
    public static final String MAIL_RESTORED = "Put mail {} back";
    public static final String MAIL_COMPOSING = "Putting a mail together: files={}";
    public static final String REPLY_RECIPIENTS_FINDING = "Finding whom a reply goes to: toAll={}";
    public static final String REPLY_RECIPIENTS_FOUND = "Found whom a reply goes to: toAll={}, to={}, cc={}";
    public static final String MAIL_COMPOSED = "Put a mail together: files={}, recipients={}";
    public static final String COPIES_DISCARDING = "Moving {} unsent copies of a mail to the trash";
    public static final String MAIL_SENDING = "Sending a mail once: messageId={}";
    public static final String MAIL_SENT = "Sending a mail ended: messageId={}, mail={}, outcome={}, "
            + "byEarlierRequest={}";
    public static final String SENDING_CHECKED = "Checked whether mail {} may still be on its way: settled={}";
    public static final String SENDING_MARKED = "Mail {} may still be on its way to the mail server";
    public static final String SENDING_RELEASED = "Let go of mail {}";
    public static final String SENDING_REPEATED = "The mailbox changed, looking again for mail {}: try={}";
    public static final String SENDING_SETTLED = "It is known what became of mail {}";
    public static final String SENDING_TAKEN = "Took mail {} in hand: alone={}";
    public static final String COPIES_DISCARDED = "Moved {} unsent copies of a mail to the trash";
    public static final String EARLIER_FINDING = "Looking for an earlier mail with messageId={}";
    public static final String EARLIER_FOUND = "Looked for an earlier mail with messageId={}: sent={}";
    public static final String MAIL_STOPPING = "Deciding whether to stop mail {}: refused={}";
    public static final String MAIL_STOPPED = "Decided whether to stop mail {}: stopped={}";
    public static final String REFUSED_FINDING = "Reading which addresses of mail {} were refused";
    public static final String REFUSED_FOUND = "Read which addresses of mail {} were refused: count={}";
    public static final String SENDER_FINDING = "Finding the address of mailbox {}";
    public static final String SENDER_FOUND = "Found the address of mailbox {}";
    public static final String REPLY_SENDER_FINDING = "Finding the address a reply to mail {} leaves from";
    public static final String REPLY_SENDER_FOUND = "Found the address a reply to mail {} leaves from";
    public static final String TRANSFER_WAITING = "Mailbox {} asks for a turn to pass a file on";
    public static final String TRANSFER_STARTED = "Mailbox {} has its turn to pass a file on";
    public static final String UNDO_WRITING = "Writing an undo token: mails={}";
    public static final String UNDO_WRITTEN = "Wrote an undo token: mails={}";
    public static final String UNDO_READING = "Reading an undo token";
    public static final String UNDO_READ = "Read an undo token: mails={}";
    public static final String MAIL_READING = "Reading mail {}";
    public static final String MAIL_READ = "Read mail {}: attachments={}";
    public static final String FILE_OPENING = "Opening a file of mail {}";
    public static final String FILE_OPENED = "Opened a file of mail {}: size={}";
    public static final String INVITATION_READING = "Looking for an invitation in mail {}";
    public static final String INVITATION_READ = "Looked for an invitation in mail {}: found={}";
    public static final String TIME_CHECKING = "Checking whether the user is free from {} to {}";
    public static final String TIME_CHECKED = "Checked whether the user is free: isFree={}";
    public static final String EVENT_ANSWERING = "Answering the event of an invitation: {}";
    public static final String EVENT_ANSWERED = "Answered event {}: status={}";
    public static final String ANSWER_RESTORING = "Giving an earlier answer to an event again";
    public static final String ANSWER_RESTORED = "Gave an earlier answer to event {} again: status={}";
}
