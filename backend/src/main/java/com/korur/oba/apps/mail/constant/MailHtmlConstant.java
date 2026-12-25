package com.korur.oba.apps.mail.constant;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * What the HTML of a received mail may keep. Everything not named here is removed.
 *
 * No style and no class: CSS can fetch from other servers and can lay one thing over another, so a mail could
 * draw a false sign-in over the page. No id and no name, which a script of the page could mistake for its own.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class MailHtmlConstant {

    private MailHtmlConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final List<String> ALLOWED_TAGS = List.of("a", "address", "article", "aside", "b", "blockquote",
            "br", "caption", "center", "code", "col", "colgroup", "dd", "details", "div", "dl", "dt", "em", "fieldset",
            "figcaption", "figure", "font", "footer", "h1", "h2", "h3", "h4", "h5", "h6", "header", "hgroup", "hr", "i",
            "img", "legend", "li", "main", "nav", "ol", "p", "pre", "s", "search", "section", "small", "span", "strike",
            "strong", "sub", "summary", "sup", "table", "tbody", "td", "tfoot", "th", "thead", "tr", "u", "ul");

    public static final List<String> ALLOWED_ATTRIBUTES = List.of("align", "alt", "bgcolor", "border", "cellpadding",
            "cellspacing", "color", "colspan", "dir", "height", "lang", "rowspan", "start", "title", "valign",
            "width");

    // Elements whose words a browser does not show, such as the title of the page. Senders also hide a line that only
    // the preview of a mail program is meant to show. The parser does not read what is in an old tag such as xmp, so
    // it would be written out as it came. A drawing or a formula has rules of its own for the tags in it.
    public static final String UNSEEN_ELEMENTS = "title, script, style, template, iframe, noembed, noframes, xmp, "
            + "datalist, audio, video, canvas, svg, math, [hidden], [style~=(?i)display\\s*:\\s*none]";

    // Blocks that are left out while their words stay. Each becomes a plain one, so its words do not run into the next.
    public static final String REPLACED_BLOCKS = "form, menu, dir, optgroup, option, listing, marquee";
    public static final String TAG_BLOCK = "div";

    public static final String TAG_LINK = "a";
    public static final String LINK_ADDRESS = "href";
    // What Oba writes on each link: it opens beside Oba, and the other side learns nothing about where it was opened.
    public static final Map<String, String> LINK_ATTRIBUTES = Map.of("target", "_blank", "rel",
            "noopener noreferrer nofollow");
    public static final String TAG_IMAGE = "img";
    public static final String IMAGE_ADDRESS = "src";
    public static final String IMAGE_PROTOCOL_SHOWN = "https:";

    public static final List<String> LINK_PROTOCOLS = List.of("http", "https", "mailto");
    // http stays until it is counted as a blocked picture; it is never shown.
    public static final List<String> IMAGE_PROTOCOLS = List.of("http", "https", "data");
    // An embedded picture of these kinds is only pixels. SVG is left out: it can hold scripts.
    public static final List<String> EMBEDDED_IMAGES = List.of("data:image/png;base64,", "data:image/jpeg;base64,",
            "data:image/gif;base64,");

    // More tags than any letter has. A browser, and so jsoup, repeats tags that were left open in every paragraph after
    // them, so the memory a mail takes grows much faster than its size.
    public static final int TAGS_MAX = 20_000;

    // What the text and the tags with their attributes may hold together, the repeated ones counted each time. It is
    // twice the length of the longest mail that is read, so a mail that repeats little always stays below it.
    public static final int DOCUMENT_MAX_LENGTH = 1024 * 1024;

    // More than any person or program gives one tag. Each copy of a tag takes memory for all of them, however short.
    public static final int TAG_ATTRIBUTES_MAX = 64;

    // The most characters that ever go out, whatever the checks before it let through. A mail of nothing but escaped
    // characters is five times as long as it was, and still fits.
    public static final int OUTPUT_MAX_LENGTH = 4 * 1024 * 1024;

    public static final String HTML_OF_TEXT = "<div>%s</div>";
    public static final String HTML_LINE_BREAK = "<br>";
    public static final String TAG_LINE_BREAK = "br";
    public static final String TAG_PREFORMATTED = "pre";
    public static final Set<String> CELL_TAGS = Set.of("td", "th");
    // What a browser shows as one space; a space that must not break a line is none of it.
    public static final Pattern WHITE_SPACE = Pattern.compile("[ \\t\\n\\f\\r]+");
    // The tags that end a line when a mail that has only HTML is read as plain text.
    public static final Set<String> LINE_ENDING_TAGS = Set.of("address", "article", "aside", "blockquote", "caption",
            "center", "dd", "details", "div", "dt", "fieldset", "figcaption", "figure", "footer", "h1", "h2", "h3",
            "h4", "h5", "h6", "header", "hgroup", "hr", "legend", "li", "main", "nav", "p", "pre", "search", "section",
            "summary", "tr");

    // Pictures such as "//host/a.png", and the protocol they are fetched with.
    public static final String IMAGES_WITHOUT_PROTOCOL = "img[src~=^\\s*//]";
    public static final String PROTOCOL_OF_PAGE = "https:";

    public static final String OUTPUT_FULL = "The HTML is too long to write";
}
