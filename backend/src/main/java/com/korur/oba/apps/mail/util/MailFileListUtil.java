package com.korur.oba.apps.mail.util;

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
public final class MailFileListUtil {

    private MailFileListUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Lists the files of a mail, each once.
     *
     * @param email the mail
     * @return its attachments, then the parts of its text that are no text
     */
    public static List<StalwartEmailPart> list(StalwartEmail email) {
        // Each file by its id, in the order of the mail
        Map<String, StalwartEmailPart> files = new LinkedHashMap<>();
        // What the sender attached comes first
        addAttachments(files, email);
        // Then the photos between the paragraphs
        addFilesOfText(files, email);
        return new ArrayList<>(files.values());
    }

    private static void addAttachments(Map<String, StalwartEmailPart> files, StalwartEmail email) {
        // The same file can be attached twice, and one is enough to open it
        for (StalwartEmailPart attachment : email.attachments()) {
            files.putIfAbsent(attachment.blobId(), attachment);
        }
    }

    private static void addFilesOfText(Map<String, StalwartEmailPart> files, StalwartEmail email) {
        // The same photo is in both bodies
        List<StalwartEmailPart> bodies = new ArrayList<>(email.htmlBody());
        bodies.addAll(email.textBody());
        // The bodies hold the text itself too
        for (StalwartEmailPart part : bodies) {
            // Whatever is no text is a file
            if (!MailboxConstant.TYPE_TEXT.equalsIgnoreCase(part.type())
                    && !MailboxConstant.TYPE_HTML.equalsIgnoreCase(part.type())) {
                files.putIfAbsent(part.blobId(), part);
            }
        }
    }
}
