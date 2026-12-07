package com.korur.oba.apps.otak.outreach.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

// 2. Third-party
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;

// 3. Java SDK
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;

// 4. Internal
import com.korur.oba.apps.otak.outreach.constant.OutreachConstant;
import com.korur.oba.apps.otak.outreach.dto.internal.RenderedMailBodyInternal;
import com.korur.oba.connect.notification.dto.AttachmentEmail;

/**
 * Turns the plain-text body of an outreach mail and the stored signature into the HTML body
 * Microsoft Graph sends, so the mail reads like one written by hand in Outlook.
 *
 * The body is plain text a user typed, so it is escaped first by
 * {@link HtmlUtils#htmlEscape}; only then does it get the markup below, so no markup of a
 * template or a user ever reaches the recipient:
 * - a blank line separates paragraphs, each a p element;
 * - consecutive lines that start with "- " form one bulleted list;
 * - any other line break inside a paragraph is a br element.
 * The body sits in a div that sets the font, size, colour and line height of an Outlook mail.
 *
 * When the last paragraph starts with one of {@link OutreachConstant#FOOTER_PREFIXES} (the
 * unsubscribe and privacy note in Dutch, Turkish or English) it is rendered after the signature
 * as small grey fine print, with its plain URLs turned into links, because a note about the
 * mail itself belongs below the sender's name and not in the message.
 *
 * The signature is HTML that {@link com.korur.oba.shrine.document.helper.template.SignatureHtmlFilter}
 * already reduced to its table and cleaned, so it is placed as is, between the body and the
 * footer. Its base64 data URL pictures are moved into inline attachments, because many mail
 * clients (Outlook and Gmail among them) do not show a data URL in a received mail: each such
 * img gets a generated content id, its src becomes "cid:" plus that id, and the picture is
 * returned as an {@link AttachmentEmail} with that content id.
 *
 * Called by {@link com.korur.oba.apps.otak.outreach.service.impl.OutreachServiceImpl#send}.
 */
@Component
public class MailHtmlRenderer {

    /**
     * Renders the mail body with the signature and the footer, and collects the signature's
     * inline pictures.
     *
     * @param body          the plain-text body of the mail
     * @param signatureHtml the cleaned signature table, or null for a mail without a signature
     * @return the HTML body and the inline pictures it refers to
     * @throws IllegalArgumentException if a data URL picture of the signature is not valid base64
     */
    public RenderedMailBodyInternal render(String body, String signatureHtml) {
        List<String> paragraphs = paragraphs(body);
        String footer = null;
        // Only the last paragraph can be the footer: the same words earlier are body text.
        if (!paragraphs.isEmpty() && isFooter(paragraphs.get(paragraphs.size() - 1))) {
            footer = paragraphs.remove(paragraphs.size() - 1);
        }

        StringBuilder html = new StringBuilder(OutreachConstant.BODY_OPEN);
        for (String paragraph : paragraphs) {
            appendParagraph(html, paragraph);
        }
        html.append(OutreachConstant.DIV_CLOSE);

        List<AttachmentEmail> inlineImages = new ArrayList<>();
        if (signatureHtml != null) {
            html.append(inlineSignatureImages(signatureHtml, inlineImages));
        }

        if (footer != null) {
            appendFooter(html, footer);
        }
        return new RenderedMailBodyInternal(html.toString(), inlineImages);
    }

    /**
     * Escapes the body and splits it into its non-blank paragraphs, each without the blank
     * lines and spaces around it. Line ends of any system become one newline first, so a body
     * typed on Windows splits the same way.
     *
     * @param body the plain-text body
     * @return the escaped paragraphs, in order; a list the caller may change
     */
    private static List<String> paragraphs(String body) {
        String escaped = HtmlUtils.htmlEscape(
                body.replaceAll(OutreachConstant.LINE_BREAK_PATTERN, OutreachConstant.NEWLINE),
                OutreachConstant.HTML_ESCAPE_ENCODING);
        List<String> paragraphs = new ArrayList<>();
        for (String paragraph : escaped.split(OutreachConstant.PARAGRAPH_SEPARATOR_PATTERN)) {
            String stripped = paragraph.strip();
            if (!stripped.isEmpty()) {
                paragraphs.add(stripped);
            }
        }
        return paragraphs;
    }

    /**
     * Tells whether a paragraph is the unsubscribe and privacy note.
     *
     * @param paragraph an escaped paragraph
     * @return true when it starts with one of {@link OutreachConstant#FOOTER_PREFIXES}
     */
    private static boolean isFooter(String paragraph) {
        for (String prefix : OutreachConstant.FOOTER_PREFIXES) {
            if (paragraph.startsWith(prefix)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Appends one paragraph: its runs of list lines as lists, the lines between them as p
     * elements whose lines are joined by br elements.
     *
     * @param html      the HTML built so far
     * @param paragraph an escaped paragraph
     */
    private static void appendParagraph(StringBuilder html, String paragraph) {
        List<String> textLines = new ArrayList<>();
        List<String> listItems = new ArrayList<>();
        for (String line : paragraph.split(OutreachConstant.NEWLINE)) {
            String trimmed = line.strip();
            if (trimmed.startsWith(OutreachConstant.LIST_ITEM_PREFIX)) {
                appendText(html, textLines);
                listItems.add(trimmed.substring(OutreachConstant.LIST_ITEM_PREFIX.length()).strip());
            } else {
                appendList(html, listItems);
                textLines.add(trimmed);
            }
        }
        appendText(html, textLines);
        appendList(html, listItems);
    }

    /**
     * Appends the collected text lines as one p element and empties the list.
     *
     * @param html  the HTML built so far
     * @param lines the escaped lines; nothing is appended when empty
     */
    private static void appendText(StringBuilder html, List<String> lines) {
        if (lines.isEmpty()) {
            return;
        }
        html.append(OutreachConstant.PARAGRAPH_OPEN)
                .append(String.join(OutreachConstant.HTML_LINE_BREAK, lines))
                .append(OutreachConstant.PARAGRAPH_CLOSE);
        lines.clear();
    }

    /**
     * Appends the collected list items as one ul element and empties the list.
     *
     * @param html  the HTML built so far
     * @param items the escaped items; nothing is appended when empty
     */
    private static void appendList(StringBuilder html, List<String> items) {
        if (items.isEmpty()) {
            return;
        }
        html.append(OutreachConstant.LIST_OPEN);
        for (String item : items) {
            html.append(OutreachConstant.LIST_ITEM_OPEN).append(item).append(OutreachConstant.LIST_ITEM_CLOSE);
        }
        html.append(OutreachConstant.LIST_CLOSE);
        items.clear();
    }

    /**
     * Appends the footer as fine print, its lines joined by br elements and its URLs linked.
     * Each line is linked on its own, before the br elements exist, so a URL at the end of a
     * line can not run into the markup after it.
     *
     * @param html   the HTML built so far
     * @param footer the escaped footer paragraph
     */
    private static void appendFooter(StringBuilder html, String footer) {
        List<String> lines = new ArrayList<>();
        for (String line : footer.split(OutreachConstant.NEWLINE)) {
            lines.add(linkUrls(line.strip()));
        }
        html.append(OutreachConstant.FOOTER_OPEN)
                .append(String.join(OutreachConstant.HTML_LINE_BREAK, lines))
                .append(OutreachConstant.DIV_CLOSE);
    }

    /**
     * Turns each http or https URL of an escaped footer line into a link to itself. The text is
     * already escaped, so the URL needs no further escaping to sit in the href attribute; a
     * sentence's closing punctuation stays outside the link.
     *
     * @param escapedText one escaped line of the footer
     * @return the line with its URLs linked
     */
    private static String linkUrls(String escapedText) {
        Matcher matcher = OutreachConstant.FOOTER_URL_PATTERN.matcher(escapedText);
        StringBuilder linked = new StringBuilder();
        int copiedUntil = 0;
        while (matcher.find()) {
            String url = matcher.group();
            int end = url.length();
            while (end > 0 && OutreachConstant.URL_TRAILING_PUNCTUATION.indexOf(url.charAt(end - 1)) >= 0) {
                end--;
            }
            url = url.substring(0, end);
            linked.append(escapedText, copiedUntil, matcher.start())
                    .append(String.format(OutreachConstant.FOOTER_LINK_FORMAT, url, url));
            copiedUntil = matcher.start() + end;
        }
        linked.append(escapedText.substring(copiedUntil));
        return linked.toString();
    }

    /**
     * Moves every base64 data URL picture of the signature into an inline attachment and points
     * its img element at that attachment's content id. Other pictures (http and https) stay as
     * they are.
     *
     * @param signatureHtml the cleaned signature table
     * @param inlineImages  receives one attachment per data URL picture, in document order
     * @return the signature HTML with "cid:" sources
     * @throws IllegalArgumentException if a data URL is not valid base64
     */
    private static String inlineSignatureImages(String signatureHtml, List<AttachmentEmail> inlineImages) {
        Document document = Jsoup.parseBodyFragment(signatureHtml);
        // Kept compact, as stored: whitespace between table cells can show as gaps in a mail client.
        document.outputSettings().prettyPrint(false);
        for (Element image : document.select(OutreachConstant.IMAGE_SELECTOR)) {
            String source = OutreachConstant.WHITESPACE_PATTERN.matcher(image.attr(OutreachConstant.SOURCE_ATTRIBUTE))
                    .replaceAll("");
            Matcher dataImage = OutreachConstant.DATA_IMAGE_PATTERN.matcher(source);
            if (!dataImage.matches()) {
                continue;
            }
            String type = dataImage.group(OutreachConstant.DATA_IMAGE_TYPE_GROUP).toLowerCase(Locale.ROOT);
            byte[] content = Base64.getDecoder().decode(dataImage.group(OutreachConstant.DATA_IMAGE_CONTENT_GROUP));
            String contentId = UUID.randomUUID().toString();
            String fileName = OutreachConstant.INLINE_IMAGE_NAME_PREFIX + (inlineImages.size() + 1)
                    + OutreachConstant.FILE_EXTENSION_SEPARATOR + type;
            inlineImages.add(new AttachmentEmail(fileName, content,
                    OutreachConstant.IMAGE_CONTENT_TYPE_PREFIX + type, contentId));
            image.attr(OutreachConstant.SOURCE_ATTRIBUTE, OutreachConstant.CONTENT_ID_SCHEME + contentId);
        }
        return document.body().html();
    }
}
