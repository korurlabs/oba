package com.korur.oba.shrine.document.constant.template;

// 1. Framework-level

// 2. Third-party

// 3. Java SDK
import java.util.Set;
import java.util.regex.Pattern;

// 4. Internal

/**
 * Rules and refusal messages of the HTML of a SIGNATURE document template, read by
 * {@link com.korur.oba.shrine.document.helper.template.SignatureHtmlFilter}.
 *
 * A signature is pasted into mails that go to people outside the organization, so it may hold
 * only static markup: no element that runs code, embeds another document or submits data, no
 * event handler, and no link or picture outside the schemes listed here. The lists are
 * allow-lists where a mistake would let something through (URL schemes, picture types) and
 * deny-lists where the markup itself is harmless (elements, attributes).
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

    // -------------Elements and attributes-----------//

    /**
     * Elements that run code, load another document or plugin, submit data or change how the
     * mail's links resolve or look. Any of them inside the signature table refuses the upload.
     *
     * A style block is among them although it runs nothing: its rules apply to the whole mail,
     * not only to the signature, so a signature could restyle the body or hide the opt-out
     * footer (p{display:none}). Inline style attributes stay allowed, because they reach only
     * their own element.
     */
    public static final Set<String> FORBIDDEN_ELEMENTS = Set.of(
            "script", "noscript", "iframe", "frame", "frameset", "object", "embed", "applet", "form", "input",
            "button", "textarea", "select", "base", "link", "meta", "svg", "math", "template", "style");

    /**
     * The element whose {@link #DATA_IMAGE_ATTRIBUTE} may hold a data URL picture.
     */
    public static final String DATA_IMAGE_ELEMENT = "img";

    /**
     * The only attribute that may hold a data URL picture, and only on {@link #DATA_IMAGE_ELEMENT}.
     */
    public static final String DATA_IMAGE_ATTRIBUTE = "src";

    /**
     * Prefix of every event handler attribute (onclick, onload, onerror); compared lower-case.
     */
    public static final String EVENT_ATTRIBUTE_PREFIX = "on";

    /**
     * Attribute holding inline CSS, checked by {@link #FORBIDDEN_STYLE_TOKENS} and its url() values.
     */
    public static final String STYLE_ATTRIBUTE = "style";

    /**
     * Attributes whose value a browser or mail client follows as a URL. Each must use an allowed
     * scheme, see {@link #ALLOWED_URL_SCHEMES} and {@link #DATA_IMAGE_URL_PATTERN}.
     */
    public static final Set<String> URL_ATTRIBUTES = Set.of(
            "href", "src", "action", "formaction", "background", "poster", "cite", "longdesc", "lowsrc", "dynsrc",
            "codebase", "data", "usemap", "xlink:href", "manifest", "ping", "profile", "icon", "archive", "classid");

    /**
     * Attributes that hold several URLs in a syntax of their own; refused instead of parsed.
     */
    public static final Set<String> FORBIDDEN_ATTRIBUTES = Set.of("srcset", "imagesrcset");

    // -------------URLs-----------//

    /**
     * Schemes a link of the signature may use, compared lower-case. Relative URLs are refused:
     * a mail has no base address to resolve them against.
     */
    public static final Set<String> ALLOWED_URL_SCHEMES = Set.of("http", "https", "mailto", "tel");

    /**
     * The only data URL allowed: a base64 PNG, JPEG or GIF picture in the src attribute of an img
     * element. The send turns exactly those into inline attachments counted in the size cap; a
     * data URL anywhere else (a background attribute, a CSS url()) would go out as a data: URI,
     * which the common mail clients block, and its bytes would escape the cap, so it is refused.
     * Matched lower-case and with whitespace removed.
     */
    public static final Pattern DATA_IMAGE_URL_PATTERN =
            Pattern.compile("^data:image/(png|jpeg|gif);base64,[a-z0-9+/=]+$");

    /**
     * Characters a browser ignores inside a URL (ASCII whitespace and control characters), removed
     * before the scheme is read, so "java&#9;script:" can not pass as a relative URL.
     */
    public static final Pattern URL_IGNORED_CHARACTERS = Pattern.compile("[\\x00-\\x20\\x7F]");

    /**
     * Characters that end the scheme part of a URL; a colon after one of them belongs to a
     * relative path, not to a scheme.
     */
    public static final String URL_SCHEME_TERMINATORS = "/?#";

    // -------------CSS-----------//

    /**
     * CSS that loads or runs something, compared lower-case with whitespace removed. A backslash
     * is refused because CSS escapes could spell any of the others. image-set() (also as
     * -webkit-image-set()) and image() take a picture as a plain string, without url(), so the
     * url() check would never see it; they are refused rather than parsed.
     */
    public static final Set<String> FORBIDDEN_STYLE_TOKENS = Set.of(
            "@import", "expression(", "javascript:", "vbscript:", "behavior:", "-moz-binding", "\\",
            "image-set(", "image(");

    /**
     * The opening of a CSS url(), searched in the lower-case CSS without whitespace. Every
     * occurrence must start a match of {@link #CSS_URL_PATTERN}.
     */
    public static final String CSS_URL_FUNCTION = "url(";

    /**
     * One url() of CSS without whitespace; group 2 is the URL, checked like a URL attribute. The
     * URL may not contain a quote or a parenthesis, so a match ends at its own closing parenthesis
     * and can never run on into the next declaration and hide the url() there.
     */
    public static final Pattern CSS_URL_PATTERN = Pattern.compile("url\\((['\"]?)([^'\"()]*)\\1\\)");

    /**
     * Index of the URL group of {@link #CSS_URL_PATTERN}.
     */
    public static final int CSS_URL_GROUP = 2;

    // -------------Refusal messages-----------//

    /**
     * Longest refused value quoted in a refusal message; a refused data URL can be megabytes long.
     */
    public static final int REFUSED_VALUE_MAX_LENGTH = 100;

    /**
     * Appended to a refused value cut at {@link #REFUSED_VALUE_MAX_LENGTH}.
     */
    public static final String TRUNCATION_MARK = "...";

    public static final String TABLE_MISSING_MESSAGE = "The HTML has no <table id=\"signature\"> element";
    public static final String FORBIDDEN_ELEMENT_MESSAGE = "The signature may not contain the element: ";
    public static final String EVENT_ATTRIBUTE_MESSAGE = "The signature may not contain the event attribute: ";
    public static final String FORBIDDEN_ATTRIBUTE_MESSAGE = "The signature may not contain the attribute: ";
    public static final String URL_NOT_ALLOWED_MESSAGE = "Links and pictures may only use http, https, mailto, tel, "
            + "or a base64 PNG, JPEG or GIF data URL in the src of an img; refused: ";
    public static final String CSS_URL_UNREADABLE_MESSAGE =
            "A CSS url() must hold one URL without quotes or parentheses inside it; refused: ";
    public static final String INVALID_BASE64_MESSAGE = "A data URL picture is not valid base64: ";
    public static final String STYLE_NOT_ALLOWED_MESSAGE =
            "The signature's CSS may not import, run scripts or use escapes; refused: ";
}
