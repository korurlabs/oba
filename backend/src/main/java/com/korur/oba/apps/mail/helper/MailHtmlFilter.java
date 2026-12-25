package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Entities;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.parser.Parser;
import org.jsoup.parser.StreamParser;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;
import org.jsoup.select.NodeVisitor;

// 3. Java SDK
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailHtmlConstant;
import com.korur.oba.apps.mail.dto.internal.FilteredHtml;
import com.korur.oba.apps.mail.util.MailHtmlAttributeUtil;
import com.korur.oba.apps.mail.util.MailHtmlOutputUtil;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.apps.mail.constant.helper.MailContentLogConstant.*;

/**
 * Makes the HTML of a received mail safe to show. This is the one place where it happens: no other code passes a
 * mail's HTML on.
 *
 * Anyone can send a mail, so its HTML is hostile until proven otherwise. jsoup parses it as a browser would and
 * keeps only what {@link MailHtmlConstant} names. A picture on another server tells its owner who opened the mail
 * and when, so those are left out unless the reader asks for them, and then only over https.
 * The result is checked once more before it is written, see {@link MailHtmlOutputUtil}, so a tag that the filter
 * misread is not shown at all.
 * Its log lines hold sizes only, never a word of the mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailHtmlFilter {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailHtmlFilter.class);
    private static final Safelist SAFELIST = buildSafelist();
    private static final String NO_BASE_ADDRESS = "";

    private final LoggingService loggingService;

    /**
     * Tells whether HTML would use up the memory: a tag that is left open is repeated with its attributes in every
     * paragraph after it. Such HTML must not be given to the other methods.
     *
     * @param html the HTML as the sender wrote it
     * @return whether it has too many tags, or too many or too long attributes
     */
    public boolean isTooComplex(String html) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TAGS_COUNTING, html.length());
        // Every tag, closed or not, can make the parser repeat others
        int tags = countTags(html);
        // Few tags can still repeat one long title or address until the memory is full
        boolean isTooComplex = isBeyondLimits(html, tags);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TAGS_COUNTED, tags, isTooComplex);
        return isTooComplex;
    }

    /**
     * Filters the HTML of a mail.
     *
     * @param html             the HTML as the sender wrote it
     * @param showRemoteImages whether the reader asked for the pictures on other servers
     * @return the HTML that is safe to show and whether pictures were left out, or no HTML when it may not be shown
     */
    public FilteredHtml filter(String html, boolean showRemoteImages) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, HTML_FILTERING, html.length(), showRemoteImages);
        // Read it as a browser would
        Optional<Document> parsed = parse(html);
        // Keep only the allowed tags, attributes and addresses
        Document document = clean(parsed);
        // Leave out the pictures that would tell another server that the mail was opened
        boolean hasBlockedImages = blockImages(document, showRemoteImages);
        // What is left goes to the browser as it is, so it is checked again
        FilteredHtml filtered = write(parsed.isPresent(), document.body(), showRemoteImages, hasBlockedImages);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, HTML_FILTERED, filtered.html() != null, hasBlockedImages);
        return filtered;
    }

    /**
     * Writes plain text as HTML, for a mail that shows both together.
     *
     * @param text the text as the sender wrote it
     * @return the HTML that shows the same characters on the same lines, empty for a text without words; it
     *         still has to be filtered
     */
    public String toHtml(String text) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, HTML_WRITING, text.length());
        // A box around the words, so they stand apart from the HTML beside them
        String html = writeBox(text);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, HTML_WRITTEN, html.length());
        return html;
    }

    /**
     * Reads the HTML of a mail as plain text, for a mail that brings no text of its own.
     *
     * @param html the HTML as the sender wrote it
     * @return its text as a browser shows it: a line for each paragraph and row, whatever the lines of the source, and
     *         a space between two cells
     */
    public String toText(String html) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TEXT_TAKING, html.length());
        // Scripts and style sheets are not text, so they go first
        Document document = clean(parse(html));
        // A paragraph or a row ends a line. Going through the document once keeps this fast for a mail with a hundred
        // thousand tags, where changing the document would take minutes
        StringBuilder text = new StringBuilder();
        // Words and line ends, in the order they are read
        document.body().traverse(new LineWriter(text));
        // Nothing follows the last line
        String lines = text.toString().stripTrailing();
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TEXT_TAKEN, lines.length());
        return lines;
    }

    private int countTags(String html) {
        int tags = 0;
        // Go from one opening bracket to the next, without parsing anything
        for (int position = html.indexOf('<'); position >= 0; position = html.indexOf('<', position + 1)) {
            tags++;
        }
        return tags;
    }

    private boolean isBeyondLimits(String html, int tags) {
        // Sent to the parser it would take seconds and hundreds of megabytes
        if (tags > MailHtmlConstant.TAGS_MAX) {
            return true;
        }
        long length = 0;
        // This parser hands out one element after the other, so it stops before the repeated ones fill the memory
        try (StreamParser parser = new StreamParser(Parser.htmlParser()).parse(html, NO_BASE_ADDRESS)) {
            ElementReader elements = new ElementReader(parser.iterator());
            // Until the end of the mail, or until it is too much
            for (Element element = elements.readNext(); element != null; element = elements.readNext()) {
                length += MailHtmlOutputUtil.measure(element);
                if (length > MailHtmlConstant.DOCUMENT_MAX_LENGTH
                        || element.attributesSize() > MailHtmlConstant.TAG_ATTRIBUTES_MAX) {
                    return true;
                }
            }
            // HTML that cannot be read to its end is shown as little as HTML that is too long
            if (elements.failure != null) {
                loggingService.warn(LOG_PREFIX, LogLayer.HELPER, HTML_UNREADABLE, html.length(), elements.failure);
                return true;
            }
            // The copies it makes at an end tag inside open blocks are only found in the finished document
            return MailHtmlOutputUtil.isTooLong(parser.document());
        }
    }

    private String writeBox(String text) {
        // Nothing was written, or the part was not fetched, and an empty box would hide the text of the mail
        if (text.isBlank()) {
            return "";
        }
        // A bracket in it is a character and not the beginning of a tag
        String escaped = Entities.escape(text);
        // A browser shows a line end of the source as a space
        return MailHtmlConstant.HTML_OF_TEXT.formatted(escaped.replace("\n", MailHtmlConstant.HTML_LINE_BREAK));
    }

    private Optional<Document> parse(String html) {
        try {
            return Optional.of(Jsoup.parse(html, NO_BASE_ADDRESS));
        } catch (RuntimeException exception) {
            // Hundreds of open tags inside each other break the parser itself; the caller reports what is missing
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, HTML_UNREADABLE, html.length(),
                    exception.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private Document clean(Optional<Document> html) {
        // Nothing is left of HTML that cannot be read
        if (html.isEmpty()) {
            return Document.createShell(NO_BASE_ADDRESS);
        }
        Document parsed = html.get();
        // The words of a tag that is left out stay, so those that a browser never shows go first
        parsed.select(MailHtmlConstant.UNSEEN_ELEMENTS).remove();
        // The words of two forms or two choices stand apart, also without the form
        parsed.select(MailHtmlConstant.REPLACED_BLOCKS).tagName(MailHtmlConstant.TAG_BLOCK);
        // An address without a protocol takes that of the page, which is a web address like any other
        for (Element image : parsed.select(MailHtmlConstant.IMAGES_WITHOUT_PROTOCOL)) {
            image.attr(MailHtmlConstant.IMAGE_ADDRESS, MailHtmlConstant.PROTOCOL_OF_PAGE
                    + image.attr(MailHtmlConstant.IMAGE_ADDRESS).trim());
        }
        Document document = new Cleaner(SAFELIST).clean(parsed);
        document.outputSettings(new Document.OutputSettings().prettyPrint(false));
        return document;
    }

    private boolean blockImages(Document document, boolean showRemoteImages) {
        boolean hasBlockedImages = false;
        // Every picture that would be fetched when the mail is shown
        for (Element image : document.select("img[src]")) {
            // Any other would tell its owner who opened the mail, and when
            if (!MailHtmlAttributeUtil.isShownImage(image.attr(MailHtmlConstant.IMAGE_ADDRESS), showRemoteImages)) {
                // The picture's description stays, so the reader knows what is missing
                image.removeAttr(MailHtmlConstant.IMAGE_ADDRESS);
                hasBlockedImages = true;
            }
        }
        return hasBlockedImages;
    }

    private FilteredHtml write(boolean isRead, Element body, boolean showRemoteImages, boolean hasBlockedImages) {
        // The parser failed on it, so there is nothing that could be checked
        if (!isRead) {
            return new FilteredHtml(null, false);
        }
        // The filter let something through that is not named, so nothing of this HTML can be trusted
        if (!MailHtmlOutputUtil.isSafe(body, showRemoteImages)) {
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, HTML_UNSAFE);
            return new FilteredHtml(null, false);
        }
        // Written out, the copies of a tag no longer share their attributes
        Optional<String> html = Optional.empty();
        if (!MailHtmlOutputUtil.isTooLong(body)) {
            html = MailHtmlOutputUtil.write(body);
        }
        // The reader gets the text instead
        if (html.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.HELPER, HTML_TOO_LONG);
            return new FilteredHtml(null, false);
        }
        return new FilteredHtml(html.get(), hasBlockedImages);
    }

    private static Safelist buildSafelist() {
        Safelist safelist = Safelist.none()
                .addTags(MailHtmlConstant.ALLOWED_TAGS.toArray(new String[0]))
                .addAttributes(":all", MailHtmlConstant.ALLOWED_ATTRIBUTES.toArray(new String[0]))
                .addAttributes(MailHtmlConstant.TAG_LINK, MailHtmlConstant.LINK_ADDRESS)
                .addProtocols(MailHtmlConstant.TAG_LINK, MailHtmlConstant.LINK_ADDRESS,
                        MailHtmlConstant.LINK_PROTOCOLS.toArray(new String[0]))
                .addAttributes(MailHtmlConstant.TAG_IMAGE, MailHtmlConstant.IMAGE_ADDRESS)
                .addProtocols(MailHtmlConstant.TAG_IMAGE, MailHtmlConstant.IMAGE_ADDRESS,
                        MailHtmlConstant.IMAGE_PROTOCOLS.toArray(new String[0]));
        // Whatever the sender wrote, Oba's own attributes win
        for (Map.Entry<String, String> attribute : MailHtmlConstant.LINK_ATTRIBUTES.entrySet()) {
            safelist.addEnforcedAttribute(MailHtmlConstant.TAG_LINK, attribute.getKey(), attribute.getValue());
        }
        return safelist;
    }

    // Hands out one element after the other, and stops when the parser itself fails on hostile HTML.
    @RequiredArgsConstructor
    private static final class ElementReader {

        private final Iterator<Element> elements;
        private String failure;

        private Element readNext() {
            try {
                // Asking for the next one is what makes the parser read on
                if (elements.hasNext()) {
                    return elements.next();
                }
            } catch (RuntimeException exception) {
                // Its message can quote the mail, so only its kind is kept, and whoever reads the elements logs it
                failure = exception.getClass().getSimpleName();
            }
            return null;
        }
    }

    // Writes the text of a document as a browser shows it, with the end of a line where one is seen.
    @RequiredArgsConstructor
    private static final class LineWriter implements NodeVisitor {

        private final StringBuilder text;
        private int openPreformatted;

        @Override
        public void head(Node node, int depth) {
            boolean isAtLineStart = text.isEmpty() || text.charAt(text.length() - 1) == '\n';
            boolean isAfterSpace = isAtLineStart || text.charAt(text.length() - 1) == ' ';
            // Words are text, a line break is written as one, and a paragraph starts on a line of its own
            if (node instanceof TextNode words) {
                appendWords(words.getWholeText(), isAfterSpace);
            } else if (MailHtmlConstant.TAG_LINE_BREAK.equals(node.nodeName())
                    || (MailHtmlConstant.LINE_ENDING_TAGS.contains(node.nodeName()) && !isAtLineStart)) {
                endLine();
            }
            // The lines of preformatted text are those of the source
            if (MailHtmlConstant.TAG_PREFORMATTED.equals(node.nodeName())) {
                openPreformatted++;
            }
        }

        @Override
        public void tail(Node node, int depth) {
            // Preformatted text can hold more of it, so only the last end counts
            if (MailHtmlConstant.TAG_PREFORMATTED.equals(node.nodeName())) {
                openPreformatted--;
            }
            // The end of a paragraph, a row or a heading ends the line, and a cell is parted from the next one
            if (MailHtmlConstant.LINE_ENDING_TAGS.contains(node.nodeName())) {
                endLine();
            } else if (MailHtmlConstant.CELL_TAGS.contains(node.nodeName()) && !text.isEmpty()
                    && text.charAt(text.length() - 1) != '\n') {
                text.append(' ');
            }
        }

        private void endLine() {
            // Preformatted text keeps its empty lines and the spaces around its words
            if (openPreformatted > 0) {
                text.append('\n');
                return;
            }
            // A space at the end of a line is not seen
            while (!text.isEmpty() && text.charAt(text.length() - 1) == ' ') {
                text.setLength(text.length() - 1);
            }
            boolean isAfterEmptyLine = text.length() > 1 && text.charAt(text.length() - 1) == '\n'
                    && text.charAt(text.length() - 2) == '\n';
            // Lay-out tables leave many empty lines behind; one is enough to part two paragraphs, and none at the top
            if (!text.isEmpty() && !isAfterEmptyLine) {
                text.append('\n');
            }
        }

        private void appendWords(String words, boolean isAfterSpace) {
            // Preformatted text is shown as it is written
            if (openPreformatted > 0) {
                text.append(words);
                return;
            }
            // Many mail programs wrap their source, which must not break a sentence
            String shown = MailHtmlConstant.WHITE_SPACE.matcher(words).replaceAll(" ");
            // The space between two tags of the source is seen once, and not at the start of a line
            if (isAfterSpace && shown.startsWith(" ")) {
                shown = shown.substring(1);
            }
            text.append(shown);
        }
    }
}
