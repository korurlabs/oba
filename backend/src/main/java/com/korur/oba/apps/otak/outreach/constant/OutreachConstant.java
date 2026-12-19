package com.korur.oba.apps.otak.outreach.constant;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.regex.Pattern;

// 4. Internal

/**
 * Field names, limits and validation messages of the outreach domain. The title limit
 * repeats the column size of otak.outreaches, so a request that passes validation always
 * fits the table. The limits and messages of the mail itself are in
 * {@link com.korur.oba.apps.otak.mail.constant.MailConstant}.
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class OutreachConstant {

    private OutreachConstant() {
        // Private constructor to prevent instantiation
    }

    // -------------Field names-----------//

    public static final String FIELD_ID = "id";
    public static final String FIELD_OUTREACH_ID = "outreachId";
    public static final String FIELD_ORGANIZATION_ID = "organizationId";
    public static final String FIELD_RELATION_ID = "relationId";
    public static final String FIELD_CAMPAIGN_ID = "campaignId";
    public static final String FIELD_STATUS = "status";
    public static final String FIELD_CREATED_AT = "createdAt";
    public static final String FIELD_MAIL = "mail";
    public static final String FIELD_MAIL_TEMPLATE_ID = "mailTemplateId";
    public static final String FIELD_CONTACT_ID = "contactId";
    public static final String FIELD_MAIL_SENDER_ID = "mailSenderId";
    public static final String FIELD_DOCUMENT_TEMPLATE_IDS = "documentTemplateIds";
    public static final String FIELD_SIGNATURE_TEMPLATE_ID = "signatureTemplateId";
    public static final String FIELD_TYPE = "type";
    public static final String FIELD_SIZE_BYTES = "sizeBytes";
    public static final String FIELD_MAX_SIZE_BYTES = "maxSizeBytes";
    public static final String FIELD_TITLE = "title";
    public static final String FIELD_TARGET_OUTREACH_ID = "targetOutreachId";

    /**
     * Mail address of a contact, which the list search matches besides the contact's name.
     */
    public static final String FIELD_CONTACT_EMAIL = "email";

    // -------------Limits-----------//

    public static final int TITLE_MAX_LENGTH = 200;
    public static final int SEARCH_MAX_LENGTH = 200;

    /**
     * Longest mail address a test send takes, the column size of otak.outreach_test_sends.sent_to.
     */
    public static final int RECIPIENT_MAX_LENGTH = 254;

    // -------------Search-----------//

    /**
     * Wraps a search keyword so the LIKE filter matches it anywhere in a value.
     */
    public static final String LIKE_WILDCARD = "%";

    /**
     * Largest total size of the attachments sent with one outreach. Graph refuses a sendMail
     * request over about 4 MB, and base64 makes an attachment a third larger.
     */
    public static final long ATTACHMENTS_MAX_BYTES = 3L * 1024 * 1024;

    // -------------Send-----------//

    /**
     * Line breaks of a plain-text body, in any of the three conventions; each becomes
     * {@link #NEWLINE} before the body is split.
     */
    public static final String LINE_BREAK_PATTERN = "\\r\\n|\\r|\\n";

    /**
     * The one line break the renderer splits on.
     */
    public static final String NEWLINE = "\n";

    /**
     * A blank line, possibly holding spaces, between two paragraphs of a plain-text body.
     */
    public static final String PARAGRAPH_SEPARATOR_PATTERN = "\\n\\s*\\n";

    /**
     * Start of a line that is a list item; consecutive such lines form one list.
     */
    public static final String LIST_ITEM_PREFIX = "- ";

    /**
     * Encoding the body is escaped for. The mail goes out as UTF-8, so only the characters that
     * HTML gives a meaning (less-than, greater-than, ampersand and quotes) are escaped.
     */
    public static final String HTML_ESCAPE_ENCODING = "UTF-8";

    /**
     * How the unsubscribe and privacy paragraph of a mail starts, in Dutch, Turkish and English.
     * When the last paragraph starts with one of these, it is rendered after the signature as a
     * small grey footer instead of as body text. None holds a character that HTML escaping
     * changes, so they also match the escaped body.
     */
    public static final List<String> FOOTER_PREFIXES =
            List.of("U ontvangt deze e-mail", "Bu e-postayı", "You receive this e-mail");

    /**
     * Opens the body: the fonts, size, colour and spacing a hand-written Outlook mail uses.
     */
    public static final String BODY_OPEN =
            "<div style=\"font-family:'Segoe UI', Arial, sans-serif;font-size:11pt;color:#1f1f1f;line-height:1.4;\">";

    /**
     * Opens the footer: smaller and grey, so it reads as fine print below the signature.
     */
    public static final String FOOTER_OPEN = "<div style=\"margin-top:12pt;font-family:'Segoe UI', Arial, sans-serif;"
            + "font-size:8.5pt;color:#6b7280;line-height:1.4;\">";

    public static final String DIV_CLOSE = "</div>";

    /**
     * Opens a paragraph. Outlook gives a paragraph no margin of its own, so the gap is set here.
     */
    public static final String PARAGRAPH_OPEN = "<p style=\"margin:0 0 11pt 0;\">";
    public static final String PARAGRAPH_CLOSE = "</p>";
    public static final String LIST_OPEN = "<ul style=\"margin:0 0 11pt 0;padding-left:18pt;\">";
    public static final String LIST_CLOSE = "</ul>";
    public static final String LIST_ITEM_OPEN = "<li>";
    public static final String LIST_ITEM_CLOSE = "</li>";

    /**
     * HTML line break between the lines of one paragraph.
     */
    public static final String HTML_LINE_BREAK = "<br>";

    /**
     * An http or https URL in the escaped footer text. It stops at whitespace and at an escaped
     * quote or angle bracket, so a link never runs into the text around it.
     */
    public static final Pattern FOOTER_URL_PATTERN =
            Pattern.compile("https?://(?:(?!&quot;|&#39;|&lt;|&gt;)\\S)+");

    /**
     * Punctuation that ends a sentence rather than the URL before it; cut from the end of a link.
     */
    public static final String URL_TRAILING_PUNCTUATION = ".,;:!?)";

    /**
     * A footer link; both placeholders take the escaped URL, which holds no raw quote.
     */
    public static final String FOOTER_LINK_FORMAT = "<a href=\"%s\" style=\"color:#6b7280;\">%s</a>";

    // -------------Signature pictures-----------//

    /**
     * Picture elements of a signature whose source may be a data URL.
     */
    public static final String IMAGE_SELECTOR = "img[src]";
    public static final String SOURCE_ATTRIBUTE = "src";

    /**
     * A base64 data URL of a PNG, JPEG or GIF picture, with whitespace already removed. Group 1
     * is the picture type, group 2 the base64 content.
     */
    public static final Pattern DATA_IMAGE_PATTERN =
            Pattern.compile("^data:image/(png|jpeg|gif);base64,(.+)$", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    public static final int DATA_IMAGE_TYPE_GROUP = 1;
    public static final int DATA_IMAGE_CONTENT_GROUP = 2;

    /**
     * Whitespace a data URL may hold between its base64 characters.
     */
    public static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s");

    /**
     * Scheme of an img source that names an inline attachment by its content id.
     */
    public static final String CONTENT_ID_SCHEME = "cid:";
    public static final String IMAGE_CONTENT_TYPE_PREFIX = "image/";

    /**
     * File name of an inline signature picture: this prefix, its number and its type, such as
     * signature-1.png.
     */
    public static final String INLINE_IMAGE_NAME_PREFIX = "signature-";
    public static final String FILE_EXTENSION_SEPARATOR = ".";

    // -------------Validation messages-----------//

    public static final String RELATION_REQUIRED_MESSAGE = "Relation is required";
    public static final String CONTACT_REQUIRED_MESSAGE = "Contact is required";
    public static final String TITLE_REQUIRED_MESSAGE = "Title is required";
    public static final String TITLE_SIZE_MESSAGE = "Title can not be longer than 200 characters";
    public static final String MAIL_REQUIRED_MESSAGE = "Mail is required";
    public static final String DOCUMENT_TEMPLATE_ID_REQUIRED_MESSAGE = "Document template id can not be null";
    public static final String MAIL_SENDER_REQUIRED_MESSAGE = "Mail sender is required";
    public static final String ONE_MAIL_SOURCE_MESSAGE = "Give either a mail template or a mail, not both and not neither";
    public static final String TYPE_REQUIRED_MESSAGE = "Type is required";
    public static final String MAIL_TEMPLATE_NOT_FOR_TYPE_MESSAGE = "Only a mail outreach takes a mail template";
    public static final String MAIL_NOT_FOR_TYPE_MESSAGE = "Only a mail outreach takes a mail";
    public static final String DOCUMENT_TEMPLATES_NOT_FOR_TYPE_MESSAGE = "Only a mail outreach takes document templates";
    public static final String SIGNATURE_NOT_FOR_TYPE_MESSAGE = "Only a mail outreach takes a signature";
    public static final String SEARCH_SIZE_MESSAGE = "Search can not be longer than 200 characters";
    public static final String RECIPIENT_REQUIRED_MESSAGE = "Recipient is required";
    public static final String RECIPIENT_FORMAT_MESSAGE = "Recipient is not a valid mail address";
    public static final String RECIPIENT_SIZE_MESSAGE = "Recipient can not be longer than 254 characters";
    public static final String TARGET_OUTREACH_REQUIRED_MESSAGE = "Target outreach is required";
    public static final String TARGET_OUTREACH_IS_SOURCE_MESSAGE = "The target outreach must be another outreach than the one converted";
}
