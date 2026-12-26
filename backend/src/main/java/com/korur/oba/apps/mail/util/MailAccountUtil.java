package com.korur.oba.apps.mail.util;

// 3. Java SDK
import java.util.Optional;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.entity.embedded.UserProfile;
import com.korur.oba.shrine.identity.mapper.UserFullNameMapper;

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
        // An account needs a name, so the address stands in for one
        return selectName(user.getProfile(), localPart);
    }

    private static String selectName(UserProfile profile, String localPart) {
        // A user who filled in nothing is loaded without a profile
        if (profile == null) {
            return localPart;
        }
        return UserFullNameMapper.fullNameOf(profile.getFirstName(), profile.getLastName(), localPart);
    }
}
