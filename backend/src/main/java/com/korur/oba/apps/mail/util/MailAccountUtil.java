package com.korur.oba.apps.mail.util;

// 3. Java SDK
import java.util.Objects;
import java.util.Optional;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;

/**
 * Names mail accounts.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class MailAccountUtil {

    private MailAccountUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Reads the part of a mailbox's address before the @, which names the account within its domain.
     *
     * @param mailbox the address
     * @return that part, or empty text without a mailbox
     */
    public static String readLocalPart(Optional<String> mailbox) {
        // Somebody whose address is elsewhere has no mailbox
        String address = mailbox.orElse("");
        // A name can hold an @ in quotes, so the last one counts
        return address.substring(0, Math.max(address.lastIndexOf('@'), 0));
    }

    /**
     * Builds the name others see on a person's mail.
     *
     * @param user      the person
     * @param localPart the part of their address before the @
     * @return their name, or that part when they gave none
     */
    public static String buildDisplayName(User user, String localPart) {
        // Either name can be missing
        String firstName = Objects.toString(user.getProfile().getFirstName(), "");
        String lastName = Objects.toString(user.getProfile().getLastName(), "");
        String displayName = (firstName + " " + lastName).trim();
        // An account needs a name
        return selectName(displayName, localPart);
    }

    private static String selectName(String displayName, String localPart) {
        if (displayName.isEmpty()) {
            return localPart;
        }
        return displayName;
    }
}
