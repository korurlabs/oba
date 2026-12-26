package com.korur.oba.apps.mail.util;

// 3. Java SDK
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;
import com.korur.oba.apps.mail.dto.internal.MailRecipients;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartEmail;
import com.korur.oba.connect.stalwart.dto.StalwartEmailAddress;

/**
 * Decides whom the answer to a mail goes to. The user is shown these people before they answer and the answer goes to
 * the same ones, so both ask here. The names and addresses come from the sender of the mail.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-26
 * @updated 2026-12-26
 */
public final class MailRecipientUtil {

    private MailRecipientUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Finds whom a plain answer goes to: the addresses the sender wants answers at, or else the sender. For a mail of
     * the user's side it is everybody it was for, because that answer is a second mail to them.
     *
     * @param email     the mail to answer
     * @param isOwnMail whether the user's side sent it
     * @return the people, each once; nobody when the mail names none
     */
    public static MailRecipients findForReply(StalwartEmail email, boolean isOwnMail) {
        // Whoever waits for an answer
        List<StalwartEmailAddress> answered = selectAnswered(email, isOwnMail);
        // Nobody gets it twice, and nobody else gets a copy
        return MailRecipients.builder().to(selectNew(answered, new HashSet<>())).cc(List.of()).build();
    }

    /**
     * Finds whom an answer to everybody goes to: whoever gets a plain answer and the others the mail was for, in To
     * and in Cc as they were there. The user does not write to themselves. A colleague who wrote from a shared mailbox
     * the user is in does get the answer there.
     *
     * @param mailboxes the mailboxes the user's sign-in opened
     * @param email     the mail to answer
     * @param isOwnMail whether the user's side sent it
     * @param sender    the address the answer leaves from
     * @return the people, each once; the same as for a plain answer when nobody else is in To
     */
    public static MailRecipients findForReplyAll(OpenMailboxes mailboxes, StalwartEmail email, boolean isOwnMail,
                                                 String sender) {
        // Whoever waits for an answer
        List<StalwartEmailAddress> answered = selectAnswered(email, isOwnMail);
        // Who is left out, and later everybody who is named already
        Set<String> known = selectWriter(mailboxes, isOwnMail, sender);
        // They come first
        List<StalwartEmailAddress> to = selectNew(answered, known);
        // A mail to info and to the user is one mail to the user
        known.addAll(selectOwnAddresses(mailboxes, isOwnMail));
        // The others it was for
        to.addAll(selectNew(selectReachable(email.to()), known));
        // The ones who only got a copy get one again
        List<StalwartEmailAddress> cc = selectNew(selectReachable(email.cc()), known);
        // Somebody has to be in To, also in the answer to a note to oneself
        return MailRecipients.builder().to(selectFilled(to, findForReply(email, isOwnMail).to())).cc(cc).build();
    }

    private static List<StalwartEmailAddress> selectAnswered(StalwartEmail email, boolean isOwnMail) {
        // A second mail to the same people, not one to oneself
        if (isOwnMail) {
            return email.to();
        }
        // The sender may want the answer elsewhere
        if (!email.replyTo().isEmpty()) {
            return email.replyTo();
        }
        return email.from();
    }

    private static Set<String> selectWriter(OpenMailboxes mailboxes, boolean isOwnMail, String sender) {
        Set<String> writer = new HashSet<>();
        // The answer does not go back to the address it leaves from
        writer.add(sender.toLowerCase(Locale.ROOT));
        // The user reads it already when they answer from a shared mailbox, but may have sent it to themselves
        if (!isOwnMail) {
            writer.add(mailboxes.accounts().get(MailboxKey.OWN).name().toLowerCase(Locale.ROOT));
        }
        return writer;
    }

    private static Set<String> selectOwnAddresses(OpenMailboxes mailboxes, boolean isOwnMail) {
        Set<String> addresses = new HashSet<>();
        // Whom the user chose themselves gets the next mail too
        if (isOwnMail) {
            return addresses;
        }
        // Their own, and the shared ones they read
        for (StalwartAccount account : mailboxes.accounts().values()) {
            addresses.add(account.name().toLowerCase(Locale.ROOT));
        }
        return addresses;
    }

    private static List<StalwartEmailAddress> selectReachable(List<StalwartEmailAddress> people) {
        List<StalwartEmailAddress> reachable = new ArrayList<>();
        // One broken address among many would stop the answer for all of them
        for (StalwartEmailAddress person : people) {
            // A list can name somebody without an address, or with one no mail can go to
            if (person.email() != null && MailboxConstant.ADDRESS.matcher(person.email()).matches()) {
                reachable.add(person);
            }
        }
        return reachable;
    }

    /** Selects who is not known yet and makes them known. */
    private static List<StalwartEmailAddress> selectNew(List<StalwartEmailAddress> people, Set<String> known) {
        List<StalwartEmailAddress> selected = new ArrayList<>();
        // In the order the mail names them
        for (StalwartEmailAddress person : people) {
            // Capitals make no difference in an address
            if (person.email() != null && known.add(person.email().toLowerCase(Locale.ROOT))) {
                // The name is foreign text and may not start a header of its own
                selected.add(new StalwartEmailAddress(
                        MailHeaderTextUtil.clean(person.name(), MailboxConstant.SUBJECT_MAX_LENGTH), person.email()));
            }
        }
        return selected;
    }

    private static List<StalwartEmailAddress> selectFilled(List<StalwartEmailAddress> to,
                                                           List<StalwartEmailAddress> answered) {
        // Everybody in To was the user
        if (to.isEmpty()) {
            return answered;
        }
        return to;
    }
}
