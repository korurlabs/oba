package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;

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
     * Reads the text and the HTML of a mail.
     *
     * @param email            the mail
     * @param showRemoteImages whether the reader asked for the pictures on other servers
     * @return the content, safe to show
     */
    public MailContent read(StalwartEmail email, boolean showRemoteImages) {
        // The parts the sender wrote as plain text, or as HTML where there is no plain text
        String plainText = joinText(email, email.textBody(), MailboxConstant.TYPE_TEXT);
        String htmlOfText = joinText(email, email.textBody(), MailboxConstant.TYPE_HTML);
        // The parts the sender wrote as HTML
        String html = joinText(email, email.htmlBody(), MailboxConstant.TYPE_HTML);
        // The text to show: both kinds, when a mail mixes them
        String text = (plainText.trim() + "\n\n" + mailHtmlFilter.toText(htmlOfText)).trim();
        boolean isCut = isCut(email);
        if (html.isBlank()) {
            return new MailContent(text, null, false, isCut);
        }
        FilteredHtml filtered = mailHtmlFilter.filter(html, showRemoteImages);
        return new MailContent(text, filtered.html(), filtered.hasBlockedImages(), isCut);
    }

    private String joinText(StalwartEmail email, List<StalwartEmailPart> parts, String type) {
        StringBuilder joined = new StringBuilder();
        for (StalwartEmailPart part : parts) {
            StalwartEmailText text = email.bodyValues().get(part.partId());
            boolean fits = joined.length() < MailboxConstant.TEXT_MAX_BYTES;
            if (fits && text != null && type.equalsIgnoreCase(part.type())) {
                joined.append(text.value()).append('\n');
            }
        }
        return joined.toString();
    }

    private boolean isCut(StalwartEmail email) {
        long length = 0;
        List<StalwartEmailPart> parts = new ArrayList<>(email.textBody());
        parts.addAll(email.htmlBody());
        for (StalwartEmailPart part : parts) {
            StalwartEmailText text = email.bodyValues().get(part.partId());
            if (text != null) {
                length += text.value().length();
                if (text.isTruncated()) {
                    return true;
                }
            }
        }
        return length >= 2L * MailboxConstant.TEXT_MAX_BYTES;
    }
}
