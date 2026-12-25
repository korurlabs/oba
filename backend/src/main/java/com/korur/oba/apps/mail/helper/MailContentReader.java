package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.dto.internal.FilteredHtml;
import com.korur.oba.apps.mail.dto.internal.MailContent;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailPart;
import com.korur.oba.connect.stalwart.dto.StalwartEmailText;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

import static com.korur.oba.apps.mail.constant.helper.MailContentLogConstant.*;

/**
 * Reads what a mail says from its parts. A mail can bring its text plain, as HTML, or both, each in several parts.
 * Its log lines hold sizes only, never a word of the mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailContentReader {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailContentReader.class);
    private static final StalwartEmailText TEXT_NOT_FETCHED = new StalwartEmailText("", true);

    private final MailHtmlFilter mailHtmlFilter;
    private final LoggingService loggingService;

    /**
     * Tells whether the text of a mail is small enough to be fetched. The mail server cuts each part and not the mail,
     * so a mail of many parts could otherwise fill the memory.
     *
     * @param email the mail, with the sizes of its parts
     * @return whether its text may be fetched
     */
    public boolean isReadable(StalwartEmail email) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, SIZE_CHECKING, email.id());
        // What the server says about each part, before any of them is fetched
        long size = sumSizes(email);
        // More than this is not worth the memory: nobody reads a mail that long
        boolean isReadable = size <= MailboxConstant.TEXT_TOTAL_MAX_BYTES;
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, SIZE_CHECKED, email.id(), size, isReadable);
        return isReadable;
    }

    /**
     * Reads the text and the HTML of a mail. Of a mail that is too much to read only the beginning is left.
     *
     * @param email            the mail
     * @param texts            the text of its parts, by part id; empty for a mail that is not readable
     * @param showRemoteImages whether the reader asked for the pictures on other servers
     * @return the content, safe to show
     */
    public MailContent read(StalwartEmail email, Map<String, StalwartEmailText> texts, boolean showRemoteImages) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, CONTENT_READING, email.id(), texts.size());
        // The parts the sender wrote as plain text, or as HTML where there is no plain text
        JoinedText plainText = joinTexts(selectTexts(texts, email.textBody(), MailboxConstant.TYPE_TEXT));
        // A mail without plain text names its HTML in the place of the text
        JoinedText htmlOfText = dropTooComplex(joinTexts(selectTexts(texts, email.textBody(),
                MailboxConstant.TYPE_HTML)));
        // The parts the sender wrote as HTML, with the plain notes between them
        JoinedText html = dropTooComplex(joinTexts(selectShownHtml(texts, email.htmlBody())));
        // The HTML to show, without what could harm the reader
        FilteredHtml filtered = filterHtml(html.value(), showRemoteImages);
        // The reader is told when anything is missing, whichever part it was in
        boolean isCut = isAnythingMissing(plainText, htmlOfText, html, filtered);
        // The text to show: both kinds, when a mail mixes them
        String text = selectText(email, plainText.value(), mailHtmlFilter.toText(htmlOfText.value()), isCut);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, CONTENT_READ, email.id(), text.length(),
                filtered.html() != null, isCut);
        return new MailContent(text, filtered.html(), filtered.hasBlockedImages(), isCut);
    }

    private long sumSizes(StalwartEmail email) {
        // A mail of one kind names the same part as its text and as its HTML, and it counts once
        Map<String, Long> sizes = new HashMap<>();
        List<StalwartEmailPart> parts = new ArrayList<>(email.textBody());
        parts.addAll(email.htmlBody());
        // Every part the mail shows, whatever its kind
        for (StalwartEmailPart part : parts) {
            // A photo between two paragraphs is one of these parts and is not fetched with the text
            if (part.type() != null && part.type().toLowerCase(Locale.ROOT).startsWith(MailboxConstant.TYPES_OF_TEXT)) {
                sizes.put(part.partId(), part.size());
            }
        }
        long total = 0;
        // The server cuts each part by itself, so only their sum says what would be held in memory
        for (long size : sizes.values()) {
            total += size;
        }
        return total;
    }

    private String selectText(StalwartEmail email, String plainText, String textOfHtml, boolean isCut) {
        String text = (plainText.trim() + "\n\n" + textOfHtml).trim();
        // Of a mail that is too much to read, the server still gives the beginning
        if (text.isEmpty() && isCut) {
            return Objects.requireNonNullElse(email.preview(), "");
        }
        return text;
    }

    private boolean isAnythingMissing(JoinedText plainText, JoinedText htmlOfText, JoinedText html,
                                      FilteredHtml filtered) {
        // There was something to show, and the filter does not let it out
        boolean isRefused = !html.value().isBlank() && filtered.html() == null;
        return plainText.isCut() || htmlOfText.isCut() || html.isCut() || isRefused;
    }

    private FilteredHtml filterHtml(String html, boolean showRemoteImages) {
        // Without HTML the web app shows the text
        if (html.isBlank()) {
            return new FilteredHtml(null, false);
        }
        return mailHtmlFilter.filter(html, showRemoteImages);
    }

    private List<StalwartEmailText> selectTexts(Map<String, StalwartEmailText> texts, List<StalwartEmailPart> parts,
                                                String type) {
        List<StalwartEmailText> selected = new ArrayList<>();
        // As the sender ordered them
        for (StalwartEmailPart part : parts) {
            // The parts of the other kind are read by themselves
            if (type.equalsIgnoreCase(part.type())) {
                // Without its text the part was too much to fetch
                selected.add(texts.getOrDefault(part.partId(), TEXT_NOT_FETCHED));
            }
        }
        return selected;
    }

    private List<StalwartEmailText> selectShownHtml(Map<String, StalwartEmailText> texts,
                                                    List<StalwartEmailPart> parts) {
        List<StalwartEmailText> selected = new ArrayList<>();
        boolean hasHtml = false;
        // As the sender ordered them
        for (StalwartEmailPart part : parts) {
            // Without its text the part was too much to fetch
            StalwartEmailText text = texts.getOrDefault(part.partId(), TEXT_NOT_FETCHED);
            // A note above a forwarded mail or the footer of a mailing list is plain, and is shown with the HTML
            if (MailboxConstant.TYPE_HTML.equalsIgnoreCase(part.type())) {
                selected.add(text);
                hasHtml = true;
            } else if (MailboxConstant.TYPE_TEXT.equalsIgnoreCase(part.type())) {
                selected.add(new StalwartEmailText(mailHtmlFilter.toHtml(text.value()), text.isTruncated()));
            }
        }
        // A mail of plain text only names it here too, and is shown as text
        if (!hasHtml) {
            return List.of();
        }
        return selected;
    }

    private JoinedText joinTexts(List<StalwartEmailText> texts) {
        StringBuilder joined = new StringBuilder();
        boolean isCut = false;
        // One after the other
        for (StalwartEmailText text : texts) {
            // The limit is for all parts together
            int room = MailboxConstant.TEXT_MAX_BYTES - joined.length();
            isCut = isCut || text.isTruncated() || text.value().length() > room;
            joined.append(text.value(), 0, Math.min(room, text.value().length()));
            // The next part starts on a line of its own
            if (joined.length() < MailboxConstant.TEXT_MAX_BYTES) {
                joined.append('\n');
            }
        }
        return new JoinedText(joined.toString(), isCut);
    }

    private JoinedText dropTooComplex(JoinedText html) {
        // HTML that would use up the memory is not parsed, and the text of the mail is shown instead
        if (mailHtmlFilter.isTooComplex(html.value())) {
            return new JoinedText("", true);
        }
        return html;
    }

    // The text of several parts, and whether something of it is missing.
    private record JoinedText(String value, boolean isCut) {
    }
}
