package com.korur.oba.apps.mail.helper;

// 3. Java SDK
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailPart;

/**
 * Decides which parts of a mail are its files. A photo between two paragraphs, as phones send it, belongs to the text
 * of the mail and not to its attachments, so it is looked for there too.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class MailFileListHelper {

    private MailFileListHelper() {
        throw new UnsupportedOperationException("Helper class should not be instantiated");
    }

    /**
     * Lists the files of a mail, each once.
     *
     * @param email the mail
     * @return its attachments, then the parts of its text that are no text
     */
    public static List<StalwartEmailPart> list(StalwartEmail email) {
        Map<String, StalwartEmailPart> files = new LinkedHashMap<>();
        for (StalwartEmailPart attachment : email.attachments()) {
            files.putIfAbsent(attachment.blobId(), attachment);
        }
        // The same photo is in both bodies
        List<StalwartEmailPart> bodies = new ArrayList<>(email.htmlBody());
        bodies.addAll(email.textBody());
        for (StalwartEmailPart part : bodies) {
            if (!MailboxConstant.TYPE_TEXT.equalsIgnoreCase(part.type())
                    && !MailboxConstant.TYPE_HTML.equalsIgnoreCase(part.type())) {
                files.putIfAbsent(part.blobId(), part);
            }
        }
        return new ArrayList<>(files.values());
    }
}
