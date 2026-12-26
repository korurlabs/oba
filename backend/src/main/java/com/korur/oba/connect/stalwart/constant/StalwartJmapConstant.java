package com.korur.oba.connect.stalwart.constant;

/**
 * The words of JMAP that Oba sends to Stalwart and looks for in its answers.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-26
 */
public final class StalwartJmapConstant {

    private StalwartJmapConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // The methods.
    public static final String METHOD_CALENDAR_EVENT_GET = "CalendarEvent/get";
    public static final String METHOD_CALENDAR_EVENT_PARSE = "CalendarEvent/parse";
    public static final String METHOD_CALENDAR_EVENT_QUERY = "CalendarEvent/query";
    public static final String METHOD_CALENDAR_EVENT_SET = "CalendarEvent/set";
    public static final String METHOD_CALENDAR_GET = "Calendar/get";
    public static final String METHOD_EMAIL_GET = "Email/get";
    public static final String METHOD_EMAIL_QUERY = "Email/query";
    public static final String METHOD_EMAIL_SET = "Email/set";
    public static final String METHOD_EMAIL_SUBMISSION_GET = "EmailSubmission/get";
    public static final String METHOD_EMAIL_SUBMISSION_QUERY = "EmailSubmission/query";
    public static final String METHOD_EMAIL_SUBMISSION_SET = "EmailSubmission/set";
    public static final String METHOD_IDENTITY_GET = "Identity/get";
    public static final String METHOD_MAILBOX_GET = "Mailbox/get";
    public static final String METHOD_MAILBOX_SET = "Mailbox/set";

    // The names of arguments and of fields in an answer.
    public static final String FIELD_ACCOUNTS = "accounts";
    public static final String FIELD_ACCOUNT_ID = "accountId";
    public static final String FIELD_AFTER = "after";
    public static final String FIELD_ANCHOR = "anchor";
    public static final String FIELD_ANCHOR_OFFSET = "anchorOffset";
    public static final String FIELD_ATTACHMENTS = "attachments";
    public static final String FIELD_BASE_EVENT_ID = "baseEventId";
    public static final String FIELD_BEFORE = "before";
    public static final String FIELD_BLOB_ID = "blobId";
    public static final String FIELD_BLOB_IDS = "blobIds";
    public static final String FIELD_BODY_PROPERTIES = "bodyProperties";
    public static final String FIELD_BODY_VALUES = "bodyValues";
    public static final String FIELD_CALENDAR_IDS = "calendarIds";
    public static final String FIELD_CONDITIONS = "conditions";
    public static final String FIELD_CREATE = "create";
    public static final String FIELD_CREATED = "created";
    public static final String FIELD_DELIVERED = "delivered";
    public static final String FIELD_DELIVERY_STATUS = "deliveryStatus";
    public static final String FIELD_SMTP_REPLY = "smtpReply";
    public static final String FIELD_DESCRIPTION = "description";
    public static final String FIELD_DISPOSITION = "disposition";
    public static final String FIELD_DURATION = "duration";
    public static final String FIELD_EMAIL = "email";
    public static final String FIELD_EMAIL_ID = "emailId";
    public static final String FIELD_EMAIL_IDS = "emailIds";
    public static final String FIELD_ENVELOPE = "envelope";
    public static final String FIELD_EXISTING_ID = "existingId";
    public static final String FIELD_EXPAND_RECURRENCES = "expandRecurrences";
    public static final String FIELD_FETCH_HTML_BODY_VALUES = "fetchHTMLBodyValues";
    public static final String FIELD_FETCH_TEXT_BODY_VALUES = "fetchTextBodyValues";
    public static final String FIELD_FILTER = "filter";
    public static final String FIELD_FREE_BUSY_STATUS = "freeBusyStatus";
    public static final String FIELD_HOLD_FOR = "HOLDFOR";
    public static final String FIELD_ID = "id";
    public static final String FIELD_IDENTITY_ID = "identityId";
    public static final String FIELD_IDS = "ids";
    public static final String FIELD_IDS_FOUND_BY = "#ids";
    public static final String FIELD_IF_IN_STATE = "ifInState";
    public static final String FIELD_IN_MAILBOX = "inMailbox";
    public static final String FIELD_IN_MAILBOX_OTHER_THAN = "inMailboxOtherThan";
    public static final String FIELD_IS_ASCENDING = "isAscending";
    public static final String FIELD_IS_DEFAULT = "isDefault";
    public static final String FIELD_IS_DRAFT = "isDraft";
    public static final String FIELD_IS_ORIGIN = "isOrigin";
    public static final String FIELD_IS_PERSONAL = "isPersonal";
    public static final String FIELD_KEYWORD_DRAFT = "keywords/$draft";
    public static final String FIELD_LIMIT = "limit";
    public static final String FIELD_LIST = "list";
    public static final String FIELD_LOCATIONS = "locations";
    public static final String FIELD_MAILBOX_IDS = "mailboxIds";
    public static final String FIELD_MAIL_FROM = "mailFrom";
    public static final String FIELD_MAX_BODY_VALUE_BYTES = "maxBodyValueBytes";
    public static final String FIELD_METHOD = "method";
    public static final String FIELD_METHOD_CALLS = "methodCalls";
    public static final String FIELD_METHOD_RESPONSES = "methodResponses";
    public static final String FIELD_NAME = "name";
    public static final String FIELD_NOT_CREATED = "notCreated";
    public static final String FIELD_NOT_KEYWORD = "notKeyword";
    public static final String FIELD_NOT_UPDATED = "notUpdated";
    public static final String FIELD_ON_SUCCESS_UPDATE_EMAIL = "onSuccessUpdateEmail";
    public static final String FIELD_OPERATOR = "operator";
    public static final String FIELD_PARAMETERS = "parameters";
    public static final String FIELD_PARSED = "parsed";
    public static final String FIELD_PARTICIPANTS = "participants";
    public static final String FIELD_PART_ID = "partId";
    public static final String FIELD_PATH = "path";
    public static final String FIELD_PREFIX_PARTICIPANTS = "participants/";
    public static final String FIELD_PRIMARY_ACCOUNTS = "primaryAccounts";
    public static final String FIELD_PROPERTIES = "properties";
    public static final String FIELD_PROPERTY = "property";
    public static final String FIELD_RCPT_TO = "rcptTo";
    public static final String FIELD_RECEIVED_AT = "receivedAt";
    public static final String FIELD_RESULT_OF = "resultOf";
    public static final String FIELD_ROLE = "role";
    public static final String FIELD_SEND_SCHEDULING_MESSAGES = "sendSchedulingMessages";
    public static final String FIELD_SHOW_WITHOUT_TIME = "showWithoutTime";
    public static final String FIELD_SORT = "sort";
    public static final String FIELD_START = "start";
    public static final String FIELD_STATE = "state";
    public static final String FIELD_STATUS = "status";
    public static final String FIELD_SUFFIX_PARTICIPATION_STATUS = "/participationStatus";
    public static final String FIELD_SUBJECT = "subject";
    public static final String FIELD_TEXT = "text";
    public static final String FIELD_TIME_ZONE = "timeZone";
    public static final String FIELD_TITLE = "title";
    public static final String FIELD_TYPE = "type";
    public static final String FIELD_UID = "uid";
    public static final String FIELD_UNDO_STATUS = "undoStatus";
    public static final String FIELD_UPDATE = "update";
    public static final String FIELD_UPDATED = "updated";
    public static final String FIELD_USING = "using";
    public static final String FIELD_UTC_END = "utcEnd";
    public static final String FIELD_UTC_START = "utcStart";
    public static final String FIELD_VALUE = "value";
    public static final String FIELD_VIRTUAL_LOCATIONS = "virtualLocations";

    // Fixed values of those fields.
    public static final String VALUE_ALREADY_EXISTS = "alreadyExists";
    public static final String VALUE_AND = "AND";
    public static final String VALUE_ATTACHMENT = "attachment";
    public static final String VALUE_BLOB_NOT_FOUND = "blobNotFound";
    public static final String VALUE_CANCELED = "canceled";
    public static final String VALUE_CREATED_HERE = "#";
    public static final String VALUE_INVALID_PROPERTIES = "invalidProperties";
    public static final String VALUE_NO = "no";
    public static final String VALUE_NOT_FOUND = "notFound";
    public static final String VALUE_OR = "OR";
    public static final String VALUE_REQUEST = "request";
    public static final String VALUE_OVER_QUOTA = "overQuota";
    public static final String VALUE_PENDING = "pending";
    public static final String VALUE_PATH_IDS = "/ids";

    // The ids Oba gives its calls and the objects it creates, by which it finds the answers.
    public static final String CALL_CALENDARS = "calendars";
    public static final String CALL_CHANGE = "change";
    public static final String CALL_EVENT = "event";
    public static final String CALL_EVENTS = "events";
    public static final String CALL_FOLDER = "folder";
    public static final String CALL_FOLDERS = "folders";
    public static final String CALL_FOUND = "found";
    public static final String CALL_IDENTITIES = "identities";
    public static final String CALL_LATEST = "latest";
    public static final String CALL_MAIL = "mail";
    public static final String CALL_MAILS = "mails";
    public static final String CALL_MAIL_STATE = "mailState";
    public static final String CALL_NEWEST = "newest";
    public static final String CALL_SENDING = "sending";
    public static final String CALL_SENDING_STATE = "sendingState";
    public static final String CALL_TEXTS = "texts";
}
