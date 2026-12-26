package com.korur.oba.apps.mail.util;

// 3. Java SDK
import java.util.List;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxFolder;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;

/**
 * Tells the mail the user's side wrote from the mail it received, and which mailbox the next mail of the conversation
 * leaves from. It decides who a mail is shown with, who a reply goes to and from whom, so what the user sees and what
 * is sent always agree.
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
        // Whether the sender is the user, or a shared address they wrote from
        boolean isFromUsersSide = isFromUsersSide(mailboxes, key, email);
        // Only received mail gets into Blocked, and it stays that in the bin
        boolean isBlocked = MailBlockUtil.isBlocked(folder, email);
        // The folder says whether the sender counts
        return isWrittenByUsersSide(folder, isBlocked, isFromUsersSide);
    }

    /**
     * Finds the mailbox whose address the next mail of a conversation leaves from. What the user sent from a shared
     * address is kept in their own mailbox, so for that mail the mailbox it is in would name their personal address.
     *
     * @param mailboxes  the mailboxes the user's sign-in opened
     * @param key        the mailbox the mail is in
     * @param isOutgoing whether the user's side wrote it
     * @param email      the mail
     * @return the mailbox; empty when the user's side wrote it from an address that is none of theirs now
     */
    public static Optional<MailboxKey> findSender(OpenMailboxes mailboxes, MailboxKey key, boolean isOutgoing,
                                                  StalwartEmail email) {
        // The mailbox with the address the mail is from
        Optional<MailboxKey> author = selectAuthor(mailboxes, email);
        // A mail the user wrote goes on from there, a received one from where it arrived
        return selectSender(key, isOutgoing, author);
    }

    private static boolean isWrittenByUsersSide(MailboxFolder folder, boolean isBlocked, boolean isFromUsersSide) {
        // Drafts and Sent hold only what the user's side wrote
        if (folder == MailboxFolder.DRAFTS || folder == MailboxFolder.SENT) {
            return true;
        }
        // Somebody else sent it, whatever address it names
        if (isBlocked) {
            return false;
        }
        // Anybody can write the user's address as the sender, so what arrived in another folder was received
        if (folder != MailboxFolder.ARCHIVE && folder != MailboxFolder.TRASH) {
            return false;
        }
        // The archive and the bin hold both, and a sent mail in them is still the user's own
        return isFromUsersSide;
    }

    private static Optional<MailboxKey> selectAuthor(OpenMailboxes mailboxes, StalwartEmail email) {
        // Almost always one, and none when the mail names no sender
        for (StalwartEmailAddress sender : email.from()) {
            // The user's own mailbox and the shared ones they are in
            for (Map.Entry<MailboxKey, StalwartAccount> mailbox : mailboxes.accounts().entrySet()) {
                // Capitals make no difference in an address
                if (mailbox.getValue().name().equalsIgnoreCase(sender.email())) {
                    return Optional.of(mailbox.getKey());
                }
            }
        }
        return Optional.empty();
    }

    private static Optional<MailboxKey> selectSender(MailboxKey key, boolean isOutgoing, Optional<MailboxKey> author) {
        // A mail to info is answered from info
        if (!isOutgoing) {
            return Optional.of(key);
        }
        return author;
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
        for (List<StalwartEmailAddress> recipients : List.of(email.to(), email.cc())) {
            for (StalwartEmailAddress recipient : recipients) {
                // The mail names the user as its recipient
                if (address.equalsIgnoreCase(recipient.email())) {
                    return false;
                }
            }
        }
        String domain = address.substring(address.indexOf('@') + 1);
        // Every shared mailbox of the organization: the user may have left the one they sent it from
        for (MailboxKey shared : MailboxKey.values()) {
            // The user sent it from there
            if (shared != MailboxKey.OWN && shared.buildSharedAddress(domain).equalsIgnoreCase(sender)) {
                return true;
            }
        }
        return false;
    }
}
