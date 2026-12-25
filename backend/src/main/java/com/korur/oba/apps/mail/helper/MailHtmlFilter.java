package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;
import org.jsoup.select.NodeVisitor;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Locale;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailHtmlConstant;
import com.korur.oba.apps.mail.dto.internal.FilteredHtml;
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
    private static final String IMAGE_SOURCE = "src";

    private final LoggingService loggingService;

    /**
     * Tells whether HTML has so many tags that parsing it could use up the memory. Such HTML must not be given to the
     * other methods.
     *
     * @param html the HTML as the sender wrote it
     * @return whether it has too many tags
     */
    public boolean isTooComplex(String html) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TAGS_COUNTING, html.length());
        // Every tag, closed or not, can make the parser repeat others
        int tags = countTags(html);
        // Sent to the parser it would take seconds and hundreds of megabytes
        boolean isTooComplex = tags > MailHtmlConstant.TAGS_MAX;
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TAGS_COUNTED, tags, isTooComplex);
        return isTooComplex;
    }

    /**
     * Filters the HTML of a mail.
     *
     * @param html             the HTML as the sender wrote it
     * @param showRemoteImages whether the reader asked for the pictures on other servers
     * @return the HTML that is safe to show, and whether pictures were left out
     */
    public FilteredHtml filter(String html, boolean showRemoteImages) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, HTML_FILTERING, html.length(), showRemoteImages);
        // Keep only the allowed tags, attributes and addresses
        Document document = clean(html);
        // Leave out the pictures that would tell another server that the mail was opened
        boolean hasBlockedImages = blockImages(document, showRemoteImages);
        // What is left goes to the browser as it is
        FilteredHtml filtered = new FilteredHtml(document.body().html(), hasBlockedImages);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, HTML_FILTERED, filtered.html().length(), hasBlockedImages);
        return filtered;
    }

    /**
     * Reads the HTML of a mail as plain text, for a mail that brings no text of its own.
     *
     * @param html the HTML as the sender wrote it
     * @return its text, with a line for each paragraph
     */
    public String toText(String html) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, TEXT_TAKING, html.length());
        // Scripts and style sheets are not text, so they go first
        Document document = clean(html);
        // A paragraph or a row ends a line. Going through the document once keeps this fast for a mail with a hundred
        // thousand tags, where changing the document would take minutes
        StringBuilder text = new StringBuilder();
        // Words and line ends, in the order they are read
        document.body().traverse(new LineWriter(text));
        // Lay-out tables leave many empty lines behind; one is enough to part two paragraphs
        String lines = joinLines(text.toString());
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

    private String joinLines(String wholeText) {
        StringBuilder text = new StringBuilder();
        int emptyLines = 0;
        // Go through the lines from the top
        for (String line : wholeText.split("\n")) {
            String stripped = line.strip();
            // Remember that lines were empty, but not how many
            if (stripped.isEmpty()) {
                emptyLines++;
                continue;
            }
            // The first line has nothing before it to be parted from
            if (!text.isEmpty()) {
                text.append('\n');
                // Two paragraphs are parted by one empty line
                if (emptyLines > 0) {
                    text.append('\n');
                }
            }
            text.append(stripped);
            emptyLines = 0;
        }
        return text.toString();
    }

    private Document clean(String html) {
        Document document = new Cleaner(SAFELIST).clean(Jsoup.parse(html, NO_BASE_ADDRESS));
        document.outputSettings(new Document.OutputSettings().prettyPrint(false));
        return document;
    }

    private boolean blockImages(Document document, boolean showRemoteImages) {
        boolean hasBlockedImages = false;
        // Every picture that would be fetched when the mail is shown
        for (Element image : document.select("img[src]")) {
            String source = image.attr(IMAGE_SOURCE).trim().toLowerCase(Locale.ROOT);
            boolean isEmbedded = false;
            // A picture that came with the mail tells nobody anything
            for (String embedded : MailHtmlConstant.EMBEDDED_IMAGES) {
                isEmbedded = isEmbedded || source.startsWith(embedded);
            }
            boolean isWanted = showRemoteImages && source.startsWith("https:");
            // Everything else would tell its owner who opened the mail, and when
            if (!isEmbedded && !isWanted) {
                // The picture's description stays, so the reader knows what is missing
                image.removeAttr(IMAGE_SOURCE);
                hasBlockedImages = true;
            }
        }
        return hasBlockedImages;
    }

    private static Safelist buildSafelist() {
        Safelist safelist = Safelist.none()
                .addTags(MailHtmlConstant.ALLOWED_TAGS.toArray(new String[0]))
                .addAttributes(":all", MailHtmlConstant.ALLOWED_ATTRIBUTES.toArray(new String[0]))
                .addAttributes("a", "href")
                .addProtocols("a", "href", MailHtmlConstant.LINK_PROTOCOLS.toArray(new String[0]))
                .addAttributes("img", IMAGE_SOURCE)
                .addProtocols("img", IMAGE_SOURCE, MailHtmlConstant.IMAGE_PROTOCOLS.toArray(new String[0]));
        // A link opens beside Oba, and the other side learns nothing about where it was opened from
        safelist.addEnforcedAttribute("a", "target", "_blank");
        safelist.addEnforcedAttribute("a", "rel", "noopener noreferrer nofollow");
        return safelist;
    }

    // Writes the text of a document, with the end of a line where one is seen.
    private record LineWriter(StringBuilder text) implements NodeVisitor {

        @Override
        public void head(Node node, int depth) {
            // Words are text, and a line break is written as one
            if (node instanceof TextNode words) {
                text.append(words.getWholeText());
            } else if (MailHtmlConstant.TAG_LINE_BREAK.equals(node.nodeName())) {
                text.append('\n');
            }
        }

        @Override
        public void tail(Node node, int depth) {
            // The end of a paragraph, a row or a heading ends the line
            if (MailHtmlConstant.LINE_ENDING_TAGS.contains(node.nodeName())) {
                text.append('\n');
            }
        }
    }
}
