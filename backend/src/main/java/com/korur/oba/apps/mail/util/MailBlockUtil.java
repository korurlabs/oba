package com.korur.oba.apps.mail.util;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;

/**
 * Tells which mails are dangerous. A blocked mail stays one in the bin, where it would otherwise open like any other,
 * so it is marked when it is deleted.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-25
 */
public final class MailBlockUtil {

    private MailBlockUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Tells whether a mail has to be kept from the user: it is in Blocked, or it was when it was deleted.
     *
     * @param folder the folder it is in
     * @param email  the mail
     * @return whether it is blocked
     */
    public static boolean isBlocked(MailboxFolder folder, StalwartEmail email) {
        // The folder says it, and in the bin the mark
        return isDangerous(folder, email);
    }

    private static boolean isDangerous(MailboxFolder folder, StalwartEmail email) {
        // The bin holds mail from every folder
        if (folder == MailboxFolder.TRASH) {
            // Marks that are not known count as well, because opening the mail could do harm
            return email.keywords() == null || email.hasKeyword(MailboxConstant.KEYWORD_BLOCKED);
        }
        return folder == MailboxFolder.BLOCKED;
    }
}
