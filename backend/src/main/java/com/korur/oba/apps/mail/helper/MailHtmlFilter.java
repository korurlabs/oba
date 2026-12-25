package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.safety.Cleaner;
import org.jsoup.safety.Safelist;

// 3. Java SDK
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

    private Optional<Document> parse(String html) {
        try {
            return Optional.of(Jsoup.parse(html, NO_BASE_ADDRESS));
        } catch (RuntimeException exception) {
            // Hundreds of open tags inside each other break the parser itself; the HTML is then not shown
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
}
