package com.korur.oba.apps.mail.dto.internal;

// 3. Java SDK
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * The domains of an organization's mail accounts. Both are the same, except while a mail server is tried out at a
 * domain of its own.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param emailDomain the domain of the members' addresses in Oba
 * @param mailDomain  the domain of their mailboxes
 */
public record MailAccountDomain(String emailDomain, String mailDomain) {

    /**
     * Tells which mailbox belongs to a member. Always in lower case, because the mail server takes an address with a
     * capital letter for another mailbox.
     *
     * @param email the member's address in Oba
     * @return the address of the mailbox, or empty for a member whose address is not in the organization's domain
     */
    public Optional<String> findMailbox(String email) {
        // An address in Oba may be written with capital letters
        String address = Objects.toString(email, "").toLowerCase(Locale.ROOT);
        // The same name before the @, at the domain of the mailboxes
        return moveToMailDomain(address);
    }

    /**
     * Tells whether a member's address in Oba is their mail address too. Then everybody who may have mail can get a
     * mailbox before they ask for one.
     *
     * @return whether the two domains are the same
     */
    public boolean isSignInDomain() {
        // Both are read in lower case
        return emailDomain.equals(mailDomain);
    }

    private Optional<String> moveToMailDomain(String address) {
        int domainStart = address.lastIndexOf('@') + 1;
        // Somebody whose address is elsewhere, such as a guest with a private one, gets no mailbox here
        if (domainStart < 2 || !address.substring(domainStart).equals(emailDomain)) {
            return Optional.empty();
        }
        return Optional.of(address.substring(0, domainStart) + mailDomain);
    }
}
