package com.korur.oba.apps.mail.constant;

// 3. Java SDK
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Settings of the Mail app: how much of a mailbox is shown at once, and the marks Oba reads and sets on a mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class MailboxConstant {

    private MailboxConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final int PAGE_MAX_SIZE = 100;
    public static final int PAGE_DEFAULT_SIZE = 50;
    // The id of a mail as the web app knows it: its mailbox and the mail server's id.
    public static final String MAIL_ID_PATTERN = "[a-z]{1,10}\\.[A-Za-z0-9_-]{1,255}";
    public static final Pattern MAIL_ID = Pattern.compile(MAIL_ID_PATTERN);
    public static final String MAIL_ID_REFUSED = "This is no id of a mail";
    public static final int SEARCH_MAX_LENGTH = 200;

    // The server cuts each part of a mail's text here, and Oba the whole: enough for any letter, too little to
    // keep the filter busy with a mail made to be slow.
    public static final int TEXT_MAX_BYTES = 512 * 1024;
    // The most text that is fetched of one mail, all parts together. A mail with more shows its beginning only.
    public static final long TEXT_TOTAL_MAX_BYTES = 2L * 1024 * 1024;

    // What the mail server's ids are made of; anything else is not sent to it.
    public static final String SERVER_ID_PATTERN = "[A-Za-z0-9_-]{1,255}";
    public static final String FILE_ID_REFUSED = "This is no id of a file";
    public static final Pattern SERVER_ID = Pattern.compile(SERVER_ID_PATTERN);
    // The marks of a mail, as they come back in an undo.
    public static final Pattern KEYWORD = Pattern.compile("[$A-Za-z0-9_-]{1,50}");

    public static final String ROLE_TRASH = "trash";
    // A new mailbox has no folder with these roles; each gets this name when Oba first needs it.
    public static final Map<String, String> NEW_FOLDER_NAMES = Map.of("archive", "Archive", "snoozed", "Later");

    public static final String TYPE_HTML = "text/html";
    public static final String TYPES_OF_TEXT = "text/";
    public static final String TYPE_TEXT = "text/plain";
    public static final String TYPE_UNKNOWN = "application/octet-stream";
    public static final String CONTENT_TYPE_PATTERN = "[A-Za-z0-9.+_-]+/[A-Za-z0-9.+_-]+";
    public static final Pattern CONTENT_TYPE = Pattern.compile(CONTENT_TYPE_PATTERN);
    public static final int CONTENT_TYPE_MAX_LENGTH = 127;
    public static final String FILE_WITHOUT_NAME = "attachment";
    public static final int FILE_NAME_MAX_LENGTH = 200;
    // With its dot; what is longer is a sentence with a dot in it and no kind of file.
    public static final int FILE_EXTENSION_MAX_LENGTH = 16;
    // The largest file that is passed on (25 MiB), which is also about the most other mail servers accept.
    public static final long FILE_MAX_BYTES = 25L * 1024 * 1024;
    // The copy of a file on its way to Drive.
    public static final String TEMPORARY_FILE_PREFIX = "oba-mail-";
    public static final int COPY_PIECE_BYTES = 64 * 1024;
    // The part of an upload that holds the file.
    public static final String PART_FILE = "file";
    // What a refused upload names its limit by.
    public static final String FIELD_LIMIT_BYTES = "limitBytes";

    // The mail server holds a file three times in its memory while it takes it in, and a mail with files again when it
    // builds and sends it. Measured with files of 25 MiB without a pause: two uploads and one mail take up to 700 MiB
    // of its 1 GiB, and 30 uploads end it, which stops mail for everybody. The limits count for each instance of the
    // API. Two run while a new version replaces the old one, and twice as much took up to 800 MiB.
    public static final int UPLOADS_MAX = 2;
    // The mail server refuses a second file of the same person, and the web app may send the next ones already.
    public static final int UPLOADS_PER_PERSON_MAX = 1;
    public static final int MAILS_WITH_FILES_MAX = 1;
    // Tomcat has 200 threads for all of Oba, and a request that waits holds one of them the whole time.
    public static final int TRANSFERS_WAITING_MAX = 20;
    public static final int TRANSFERS_WAITING_PER_PERSON_MAX = 3;
    // Long enough for the files of one mail to go one after the other, and short enough for a page to wait.
    public static final Duration TRANSFER_WAIT = Duration.ofSeconds(20);
    public static final Duration TRANSFER_RETRY_AFTER = Duration.ofSeconds(5);

    // The value of the Auto-Submitted header that means a person wrote the mail.
    public static final String WRITTEN_BY_A_PERSON = "no";
    // Senders nobody reads an answer at.
    public static final List<String> AUTOMATIC_SENDERS = List.of("noreply", "no-reply", "donotreply",
            "do-not-reply", "mailer-daemon");

    // What the mail standards allow for an address and leave for a subject.
    public static final int RECIPIENT_MAX_LENGTH = 320;
    // To and Cc together. A mail to more people is a newsletter, which this app is not for.
    public static final int RECIPIENTS_MAX_COUNT = 50;
    // What a refusal names the limit and the wrong addresses by.
    public static final String FIELD_LIMIT = "limit";
    public static final String FIELD_RECIPIENTS = "recipients";
    public static final int SUBJECT_MAX_LENGTH = 900;
    public static final int WRITTEN_TEXT_MAX_LENGTH = 200_000;
    public static final int FILES_MAX_COUNT = 20;

    // A line break in a subject or an address could start another header.
    public static final String ONE_LINE_PATTERN = "\\P{Cntrl}*";
    public static final Pattern ONE_LINE = Pattern.compile(ONE_LINE_PATTERN);

    // One bare address: no name, no list and no comment, which mail headers allow and a recipient here is not.
    public static final Pattern ADDRESS = Pattern.compile(
            "[^\\s\\p{Cntrl}@<>\"(),:;\\[\\]\\\\]{1,64}@[\\p{L}\\p{N}-]+(\\.[\\p{L}\\p{N}-]+)+");
    // How long the mail server keeps a sent mail back, so that it can still be undone. The recipient waits as long.
    public static final int SEND_HOLD_SECONDS = 20;
    // How often a mail is handed over when the mailbox keeps changing meanwhile, as it does when mail arrives.
    public static final int SEND_TRIES_MAX = 4;
    // How long a request without an answer may still be at work on the mail server, with room to spare.
    public static final Duration SENDING_SETTLE_PERIOD = Duration.ofMinutes(2);
    // What the mail server says when it only delivers within the organization, with the domain it was asked for.
    public static final Pattern OUTSIDE_REFUSAL = Pattern.compile("own domains, and (\\S{1,255}) is not one of them");

    // The JMAP mark for a mail that was answered, which every mail program knows.
    public static final String KEYWORD_ANSWERED = "$answered";

    // Oba's own marks: how the user answered an invitation. They live on the mail, so Oba stores nothing.
    public static final String KEYWORD_ACCEPTED = "oba-accepted";
    public static final String KEYWORD_DECLINED = "oba-declined";
    // A deleted mail that lay in Blocked. Not $junk: the server puts that on suspicious mail itself, leaves it there
    // when the user lets the mail through, and teaches its spam filter whenever somebody changes it.
    public static final String KEYWORD_BLOCKED = "oba-blocked";

    // Longer than any token Oba writes, which names four mails at most.
    public static final int UNDO_TOKEN_MAX_LENGTH = 8000;

    public static final String UNDO_TOKEN_REQUIRED_MESSAGE = "Name the token of the change to undo.";
    public static final String UNDO_TOKEN_TOO_LONG_MESSAGE = "This is no token of a change.";
    public static final String FOLDER_REQUIRED_MESSAGE = "Name the folder to move the mail to.";
    public static final String ANSWER_REQUIRED_MESSAGE = "An answer is required";
    public static final String PERIOD_START_REQUIRED_MESSAGE = "A start is required";
    public static final String PERIOD_END_REQUIRED_MESSAGE = "An end is required";
    public static final String TIME_ZONE_REQUIRED_MESSAGE = "A time zone cannot be empty";

    public static final String TYPE_CALENDAR = "text/calendar";
    // More events than anybody has in a week.
    public static final int EVENT_LIMIT = 500;
    // The newest mails that are looked through for the invitations of a week.
    public static final int INVITATION_MAIL_LIMIT = 50;
    // A week, and room for the hour it gains when the clocks change.
    public static final Duration EVENT_PERIOD_MAX = Duration.ofDays(8);
    // The words the mail server uses in a calendar.
    public static final String EVENT_REQUEST = "request";
    public static final String EVENT_CANCELLED = "cancelled";
    public static final String EVENT_DECLINED = "declined";
    public static final String EVENT_FREE = "free";
    public static final String EVENT_ORGANIZER = "owner";
    public static final String EVENT_UNANSWERED = "needs-action";
    // Every answer a calendar can hold, "tentative" from another mail program included.
    public static final Set<String> EVENT_ANSWERS = Set.of("accepted", EVENT_DECLINED, "tentative", EVENT_UNANSWERED);
}
