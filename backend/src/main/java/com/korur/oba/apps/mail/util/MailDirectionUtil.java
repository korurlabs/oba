package com.korur.oba.apps.mail.util;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;

/**
 * Tells the mail the user's side wrote from the mail it received. It decides who a mail is shown with and who a reply
 * goes to, so both always name the same person.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class MailDirectionUtil {

    private MailDirectionUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Tells whether the user's side wrote a mail.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param key       the mailbox it is in
     * @param folder    the folder it is in
     * @param email     the mail
     * @return whether it is outgoing
     */
    public static boolean isOutgoing(OpenMailboxes mailboxes, MailboxKey key, MailboxFolder folder,
                                     StalwartEmail email) {
        // Drafts and Sent hold only what the user's side wrote
        boolean isWrittenHere = folder == MailboxFolder.DRAFTS || folder == MailboxFolder.SENT;
        // The archive and the bin hold both, and a sent mail in them is still the user's own. Only received mail gets
        // into Blocked, and it stays that in the bin
        boolean isMixed = (folder == MailboxFolder.ARCHIVE || folder == MailboxFolder.TRASH)
                && !MailBlockUtil.isBlocked(folder, email);
        // Anybody can write the user's address as the sender, so what arrived in another folder was received
        return isWrittenHere || isMixed && isFromUsersSide(mailboxes, key, email);
    }

    private static boolean isFromUsersSide(OpenMailboxes mailboxes, MailboxKey key, StalwartEmail email) {
        // A mail can come without a sender
        if (email.from().isEmpty()) {
            return false;
        }
        String sender = email.from().getFirst().email();
        String address = mailboxes.accounts().get(key).name();
        // Capitals make no difference in an address
        if (address.equalsIgnoreCase(sender)) {
            return true;
        }
        // The copy of a mail from a shared address is kept in the mailbox of the person who sent it, nowhere else
        if (key != MailboxKey.OWN) {
            return false;
        }
        // A colleague can write to the user from a shared address too, and that mail was received
        for (StalwartEmailAddress recipient : email.to()) {
            // The mail names the user as its recipient
            if (address.equalsIgnoreCase(recipient.email())) {
                return false;
            }
        }
        // The shared mailboxes the user is in
        for (StalwartAccount account : mailboxes.accounts().values()) {
            // The user sent it from there
            if (account.name().equalsIgnoreCase(sender)) {
                return true;
            }
        }
        return false;
    }
}
