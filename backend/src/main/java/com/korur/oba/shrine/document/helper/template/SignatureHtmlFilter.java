package com.korur.oba.shrine.document.helper.template;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Attribute;
import org.jsoup.nodes.Comment;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.document.constant.common.DocumentFileConstant;
import com.korur.oba.shrine.document.constant.template.DocumentTemplateExceptionLogConstant;
import com.korur.oba.shrine.document.constant.template.SignatureHtmlConstant;
import com.korur.oba.shrine.document.exception.ExceptionDomainDocumentError;

/**
 * Reduces the uploaded HTML of a SIGNATURE document template to its signature table and
 * checks that table, so that what Otak later pastes into an outgoing mail is static markup
 * only.
 *
 * The uploaded file is usually a whole page (a preview with buttons, a copy script, a style
 * sheet that imports web fonts) around one table with the id "signature". Only that table is
 * kept, without its HTML comments. The page around it is dropped unchecked, because it is never
 * stored. Inside the table the upload is refused, instead of cleaned, when it holds:
 * - an element of {@link SignatureHtmlConstant#FORBIDDEN_ELEMENTS} (script, iframe, object,
 *   embed, form, a style block and the like);
 * - an event handler attribute (any attribute whose name starts with "on");
 * - a srcset-like attribute ({@link SignatureHtmlConstant#FORBIDDEN_ATTRIBUTES});
 * - a URL attribute or a CSS url() whose scheme is not http, https, mailto or tel, unless it is
 *   the src of an img holding a base64 PNG, JPEG or GIF data URL that decodes;
 * - a style attribute with @import, a script scheme, an IE expression or binding, a backslash
 *   escape, image() or image-set() ({@link SignatureHtmlConstant#FORBIDDEN_STYLE_TOKENS}), or a
 *   url() that does not read as one URL.
 * Refusing tells the author what to fix; silently dropping parts would store a signature that
 * looks different from the one uploaded.
 *
 * The HTML is parsed by jsoup with the browser's parsing rules, so entities are decoded and
 * misnested markup is resolved the way a mail client would resolve it before anything is
 * checked. Markup that the parser moves out of the table (an iframe directly inside a table
 * row, for example) is not part of the result and so never reaches a mail.
 *
 * Called by
 * {@link com.korur.oba.shrine.document.service.template.impl.DocumentTemplateServiceImpl#replaceFiles}
 * for a SIGNATURE template, before anything is uploaded.
 */
@Component
@RequiredArgsConstructor
public class SignatureHtmlFilter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(SignatureHtmlFilter.class);

    private final LoggingService loggingService;

    /**
     * Returns the signature table of the HTML, without comments, after checking every element,
     * attribute and URL in it.
     *
     * @param html the uploaded HTML file as text
     * @return the outer HTML of the signature table, the only part that is stored
     * @throws ValidationException {@link ExceptionDomainDocumentError#VAL_SIGNATURE_HTML_REFUSED}
     *         (DOC_VAL_005) when the table is missing or holds refused content; the details name
     *         the html part and the reason
     */
    public String filter(String html) {
        Document document = Jsoup.parse(html);
        // Written compactly, so the stored signature has no whitespace that a mail client could
        // render as gaps between the table cells.
        document.outputSettings().prettyPrint(false);

        Element table = document.selectFirst(SignatureHtmlConstant.SIGNATURE_SELECTOR);
        if (table == null) {
            throw refuse(SignatureHtmlConstant.TABLE_MISSING_MESSAGE);
        }

        removeComments(table);
        // getAllElements includes the table itself, so its own attributes are checked too.
        for (Element element : table.getAllElements()) {
            checkElement(element);
        }
        return table.outerHtml();
    }

    /**
     * Removes every HTML comment inside the table. Comments carry nothing a reader sees, and a
     * conditional comment is read as markup by Outlook, so none is kept.
     *
     * @param table the signature table, changed in place
     */
    private void removeComments(Element table) {
        List<Node> comments = new ArrayList<>();
        for (Element element : table.getAllElements()) {
            for (Node child : element.childNodes()) {
                if (child instanceof Comment) {
                    comments.add(child);
                }
            }
        }
        // Collected first, because removing a node while its parent's children are walked
        // would skip the next one.
        for (Node comment : comments) {
            comment.remove();
        }
    }

    /**
     * Checks one element: its name and each attribute.
     *
     * @param element an element of the signature table
     * @throws ValidationException when the element or one of its attributes is refused
     */
    private void checkElement(Element element) {
        String name = element.normalName();
        if (SignatureHtmlConstant.FORBIDDEN_ELEMENTS.contains(name)) {
            throw refuse(SignatureHtmlConstant.FORBIDDEN_ELEMENT_MESSAGE + name);
        }
        for (Attribute attribute : element.attributes()) {
            checkAttribute(name, attribute);
        }
    }

    /**
     * Checks one attribute by its lower-case name: event handlers and srcset-like attributes are
     * refused, URL attributes must hold an allowed URL, and a style attribute must hold allowed CSS.
     *
     * @param elementName the normalized name of the element that carries the attribute
     * @param attribute   an attribute of an element of the signature table
     * @throws ValidationException when the attribute is refused
     */
    private void checkAttribute(String elementName, Attribute attribute) {
        String name = attribute.getKey().toLowerCase(Locale.ROOT);
        if (name.startsWith(SignatureHtmlConstant.EVENT_ATTRIBUTE_PREFIX)) {
            throw refuse(SignatureHtmlConstant.EVENT_ATTRIBUTE_MESSAGE + name);
        }
        if (SignatureHtmlConstant.FORBIDDEN_ATTRIBUTES.contains(name)) {
            throw refuse(SignatureHtmlConstant.FORBIDDEN_ATTRIBUTE_MESSAGE + name);
        }
        if (SignatureHtmlConstant.URL_ATTRIBUTES.contains(name)) {
            // Only an img src becomes an inline attachment at send time, so only there may a data
            // URL picture stand.
            boolean dataImageAllowed = SignatureHtmlConstant.DATA_IMAGE_ELEMENT.equals(elementName)
                    && SignatureHtmlConstant.DATA_IMAGE_ATTRIBUTE.equals(name);
            checkUrl(attribute.getValue(), dataImageAllowed);
        }
        if (SignatureHtmlConstant.STYLE_ATTRIBUTE.equals(name)) {
            checkStyle(attribute.getValue());
        }
    }

    /**
     * Checks the CSS of a style attribute: no forbidden token, and every url() holds one allowed
     * URL that is not a data URL.
     *
     * @param css the CSS text
     * @throws ValidationException when the CSS is refused
     */
    private void checkStyle(String css) {
        String compact = SignatureHtmlConstant.URL_IGNORED_CHARACTERS.matcher(css).replaceAll("")
                .toLowerCase(Locale.ROOT);
        for (String token : SignatureHtmlConstant.FORBIDDEN_STYLE_TOKENS) {
            if (compact.contains(token)) {
                throw refuse(SignatureHtmlConstant.STYLE_NOT_ALLOWED_MESSAGE + token);
            }
        }
        // Each url( is checked from its own position, not by scanning for matches: a scan skips an
        // occurrence that does not match, and a match could reach over into a later declaration,
        // so a real url() behind it would never be checked. One that does not read as one URL is
        // refused.
        Matcher url = SignatureHtmlConstant.CSS_URL_PATTERN.matcher(compact);
        int start = compact.indexOf(SignatureHtmlConstant.CSS_URL_FUNCTION);
        while (start >= 0) {
            url.region(start, compact.length());
            if (!url.lookingAt()) {
                throw refuse(SignatureHtmlConstant.CSS_URL_UNREADABLE_MESSAGE + shorten(compact.substring(start)));
            }
            // A CSS picture is never turned into an inline attachment, so no data URL here.
            checkUrl(url.group(SignatureHtmlConstant.CSS_URL_GROUP), false);
            start = compact.indexOf(SignatureHtmlConstant.CSS_URL_FUNCTION, url.end());
        }
    }

    /**
     * Checks one URL. The characters a browser ignores are removed first, so the scheme read here
     * is the scheme a client would follow. Where allowed, a base64 PNG, JPEG or GIF data URL
     * passes; any other URL needs an allowed scheme, so relative URLs and javascript:, vbscript:,
     * file: and other data: URLs are refused.
     *
     * @param value            the attribute value or url() content, entities already decoded by
     *                         the parser
     * @param dataImageAllowed whether a data URL picture may stand here, true only for an img src
     * @throws ValidationException when the URL is refused
     */
    private void checkUrl(String value, boolean dataImageAllowed) {
        String compact = SignatureHtmlConstant.URL_IGNORED_CHARACTERS.matcher(value).replaceAll("");
        String url = compact.toLowerCase(Locale.ROOT);
        // Where a data URL is not allowed it falls through to the scheme check, which refuses
        // the data scheme.
        if (dataImageAllowed && SignatureHtmlConstant.DATA_IMAGE_URL_PATTERN.matcher(url).matches()) {
            checkBase64(compact);
            return;
        }
        if (!SignatureHtmlConstant.ALLOWED_URL_SCHEMES.contains(scheme(url))) {
            throw refuse(SignatureHtmlConstant.URL_NOT_ALLOWED_MESSAGE + shorten(value));
        }
    }

    /**
     * Checks that the content of a data URL picture decodes, so the send can always turn it into
     * an inline attachment. The base64 alphabet is case-sensitive, so the URL as written is
     * decoded, not its lower-case form.
     *
     * @param dataUrl the data URL without ignored characters, in its original case
     * @throws ValidationException when the content is not valid base64
     */
    private void checkBase64(String dataUrl) {
        try {
            Base64.getDecoder().decode(dataUrl.substring(dataUrl.indexOf(',') + 1));
        } catch (IllegalArgumentException e) {
            // The decoder's message names the bad character; the refusal says what to fix.
            throw refuse(SignatureHtmlConstant.INVALID_BASE64_MESSAGE + e.getMessage());
        }
    }

    /**
     * Reads the scheme of a URL that has no ignored characters left.
     *
     * @param url the lower-case URL
     * @return the scheme, or an empty string for a relative URL
     */
    private static String scheme(String url) {
        int colon = url.indexOf(':');
        if (colon <= 0) {
            return "";
        }
        String scheme = url.substring(0, colon);
        for (int i = 0; i < scheme.length(); i++) {
            // A colon after a slash, question mark or hash is part of a relative path.
            if (SignatureHtmlConstant.URL_SCHEME_TERMINATORS.indexOf(scheme.charAt(i)) >= 0) {
                return "";
            }
        }
        return scheme;
    }

    /**
     * Cuts a refused value for the refusal message, so a large data URL does not end up in the
     * response and the log line.
     *
     * @param value the refused value
     * @return the value, or its start with a truncation mark
     */
    private static String shorten(String value) {
        if (value.length() <= SignatureHtmlConstant.REFUSED_VALUE_MAX_LENGTH) {
            return value;
        }
        return value.substring(0, SignatureHtmlConstant.REFUSED_VALUE_MAX_LENGTH)
                + SignatureHtmlConstant.TRUNCATION_MARK;
    }

    /**
     * Logs the refusal at warn level, a client error, and builds the error. Returned, not thrown,
     * so each caller's throw statement stays visible.
     *
     * @param reason the refusal message shown for the html part
     * @return the validation error naming the html part
     */
    private ValidationException refuse(String reason) {
        loggingService.warn(LOG_PREFIX, LogLayer.HELPER, DocumentTemplateExceptionLogConstant.SIGNATURE_HTML_REFUSED,
                reason);
        return new ValidationException(ExceptionDomainDocumentError.VAL_SIGNATURE_HTML_REFUSED,
                Map.of(DocumentFileConstant.PART_HTML, reason));
    }
}
