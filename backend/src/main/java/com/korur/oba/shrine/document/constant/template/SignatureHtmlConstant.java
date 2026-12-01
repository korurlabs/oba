package com.korur.oba.shrine.document.constant.template;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.List;
import java.util.regex.Pattern;

// 4. Internal

/**
 * Selection and allow-list of the HTML of a SIGNATURE document template, read by
 * {@link com.korur.oba.shrine.document.helper.template.SignatureHtmlFilter}.
 *
 * A signature is pasted into mails that go to people outside the organization, so only plain
 * table layout and inline formatting is kept: every tag, attribute and URL scheme not listed here
 * is removed.
 *
 * Kept final with a private constructor to prevent instantiation or extension.
 */
public final class SignatureHtmlConstant {

    private SignatureHtmlConstant() {
        // Private constructor to prevent instantiation
    }

    // -------------Selection-----------//

    /**
     * The element the stored signature is reduced to; everything around it in the uploaded file
     * (page chrome, scripts, styles) is dropped.
     */
    public static final String SIGNATURE_SELECTOR = "table#signature";

    public static final String TABLE_MISSING_MESSAGE = "The HTML has no <table id=\"signature\"> element";

    // -------------Tags-----------//

    /**
     * Tags kept in the signature: table layout and inline text formatting.
     */
    public static final List<String> ALLOWED_TAGS = List.of(
            "table", "tbody", "thead", "tr", "td", "th", "img", "a", "span", "b", "strong", "i", "em", "br", "p",
            "div", "font");

    /**
     * The jsoup marker for attributes allowed on every allowed tag.
     */
    public static final String ALL_TAGS = ":all";

    public static final String TABLE_TAG = "table";
    public static final List<String> CELL_TAGS = List.of("td", "th");
    public static final String IMAGE_TAG = "img";
    public static final String LINK_TAG = "a";
    public static final String FONT_TAG = "font";

    // -------------Attributes-----------//

    /**
     * Layout attributes kept on every allowed tag. A style attribute reaches only its own element,
     * unlike a style block, which would restyle the whole mail.
     */
    public static final List<String> COMMON_ATTRIBUTES = List.of(
            "style", "width", "height", "align", "valign", "bgcolor");

    /**
     * Table attributes; the id keeps the stored table findable by {@link #SIGNATURE_SELECTOR}.
     */
    public static final List<String> TABLE_ATTRIBUTES = List.of("id", "cellpadding", "cellspacing", "border");

    public static final List<String> CELL_ATTRIBUTES = List.of("colspan", "rowspan");
    public static final List<String> IMAGE_ATTRIBUTES = List.of("src", "alt", "border");
    public static final List<String> LINK_ATTRIBUTES = List.of("href", "target");
    public static final List<String> FONT_ATTRIBUTES = List.of("color", "face", "size");

    // -------------URL protocols-----------//

    /**
     * The base address the table is cleaned against: none, so a relative URL fails the scheme check.
     */
    public static final String NO_BASE_URI = "";

    public static final String IMAGE_SOURCE_ATTRIBUTE = "src";
    public static final String LINK_HREF_ATTRIBUTE = "href";

    /**
     * Schemes of a picture. A data URL picture is turned into an inline attachment at send time.
     */
    public static final List<String> IMAGE_PROTOCOLS = List.of("http", "https", "data");

    /**
     * Schemes of a link. Relative links are removed too: a mail has no base address to resolve them.
     */
    public static final List<String> LINK_PROTOCOLS = List.of("http", "https", "mailto", "tel");

    // -------------Data URL pictures-----------//

    public static final String DATA_URL_PREFIX = "data:";

    /**
     * The only data URL pictures kept: base64 PNG, JPEG or GIF, with whitespace already removed.
     * Send time turns exactly these into inline attachments, so any other data URL (an SVG, a
     * broken base64 payload) would either reach the recipient as is or fail the send. Group 2 is
     * the base64 content.
     */
    public static final Pattern DATA_IMAGE_PATTERN =
            Pattern.compile("^data:image/(png|jpeg|gif);base64,(.+)$", Pattern.CASE_INSENSITIVE | Pattern.DOTALL);
    public static final int DATA_IMAGE_CONTENT_GROUP = 2;

    /**
     * Whitespace a data URL may hold between its base64 characters.
     */
    public static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s");
}
