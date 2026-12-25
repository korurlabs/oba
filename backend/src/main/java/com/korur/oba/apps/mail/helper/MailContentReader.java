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

/**
 * Reads what a mail says from its parts. A mail can bring its text plain, as HTML, or both, each in several parts.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailContentReader {

    private final MailHtmlFilter mailHtmlFilter;

    /**
     * Tells whether the text of a mail is small enough to be fetched. The mail server cuts each part and not the mail,
     * so a mail of many parts could otherwise fill the memory.
     *
     * @param email the mail, with the sizes of its parts
     * @return whether its text may be fetched
     */
    public boolean isReadable(StalwartEmail email) {
        // A mail of one kind names the same part as its text and as its HTML
        Map<String, Long> sizes = new HashMap<>();
        List<StalwartEmailPart> parts = new ArrayList<>(email.textBody());
        parts.addAll(email.htmlBody());
        for (StalwartEmailPart part : parts) {
            // A photo between two paragraphs is one of these parts and is not fetched with the text
            if (part.type() != null && part.type().toLowerCase(Locale.ROOT).startsWith(MailboxConstant.TYPES_OF_TEXT)) {
                sizes.put(part.partId(), part.size());
            }
        }
        long total = 0;
        for (long size : sizes.values()) {
            total += size;
        }
        return total <= MailboxConstant.TEXT_TOTAL_MAX_BYTES;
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
        if (!isReadable(email)) {
            return new MailContent(readBeginning(email), null, false, true);
        }
        // The parts the sender wrote as plain text, or as HTML where there is no plain text
        JoinedText plainText = joinText(texts, email.textBody(), MailboxConstant.TYPE_TEXT);
        // A mail without plain text names its HTML in the place of the text
        JoinedText htmlOfText = joinText(texts, email.textBody(), MailboxConstant.TYPE_HTML);
        // The parts the sender wrote as HTML
        JoinedText html = joinText(texts, email.htmlBody(), MailboxConstant.TYPE_HTML);
        // The text to show: both kinds, when a mail mixes them
        String text = (plainText.value().trim() + "\n\n" + mailHtmlFilter.toText(htmlOfText.value())).trim();
        // The reader is told when anything is missing, whichever part it was in
        boolean isCut = plainText.isCut() || htmlOfText.isCut() || html.isCut();
        if (text.isEmpty() && isCut) {
            text = readBeginning(email);
        }
        if (html.value().isBlank()) {
            return new MailContent(text, null, false, isCut);
        }
        FilteredHtml filtered = mailHtmlFilter.filter(html.value(), showRemoteImages);
        return new MailContent(text, filtered.html(), filtered.hasBlockedImages(), isCut);
    }

    private String readBeginning(StalwartEmail email) {
        return Objects.requireNonNullElse(email.preview(), "");
    }

    private JoinedText joinText(Map<String, StalwartEmailText> texts, List<StalwartEmailPart> parts, String type) {
        StringBuilder joined = new StringBuilder();
        boolean isCut = false;
        for (StalwartEmailPart part : parts) {
            StalwartEmailText text = texts.get(part.partId());
            if (text != null && type.equalsIgnoreCase(part.type())) {
                // The limit is for all parts together
                int room = MailboxConstant.TEXT_MAX_BYTES - joined.length();
                isCut = isCut || text.isTruncated() || text.value().length() > room;
                joined.append(text.value(), 0, Math.min(room, text.value().length()));
                if (joined.length() < MailboxConstant.TEXT_MAX_BYTES) {
                    joined.append('\n');
                }
            }
        }
        if (MailboxConstant.TYPE_HTML.equals(type) && mailHtmlFilter.isTooComplex(joined.toString())) {
            return new JoinedText("", true);
        }
        return new JoinedText(joined.toString(), isCut);
    }

    // The text of several parts, and whether something of it is missing.
    private record JoinedText(String value, boolean isCut) {
    }
}
