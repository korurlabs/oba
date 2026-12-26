package com.korur.oba.apps.mail.util;

// 3. Java SDK
import java.net.URI;
import java.net.URISyntaxException;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxConstant;

/**
 * Decides whether a link that somebody else wrote can be offered to the user to click on.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-26
 * @updated 2026-12-26
 */
public final class MailLinkUtil {

    private static final String SAFE_SCHEME = "https";

    private MailLinkUtil() {
        throw new UnsupportedOperationException("Utility class should not be instantiated");
    }

    /**
     * Tells whether a link leads to a web address over an encrypted connection, and nowhere else: a script, a file or
     * a program on the user's computer is no web address.
     *
     * @param link the link, or null
     * @return whether it does
     */
    public static boolean isWebAddress(String link) {
        // What the link says, when it is an address at all
        Optional<URI> address = readAddress(link);
        // Where it leads
        return isSafe(address);
    }

    private static Optional<URI> readAddress(String link) {
        // Far longer than any real one
        if (link == null || link.length() > MailboxConstant.LINK_MAX_LENGTH) {
            return Optional.empty();
        }
        try {
            return Optional.of(new URI(link));
        } catch (URISyntaxException exception) {
            // rule-10-no-op -- reason: a text that is no address is no link, which is the answer itself.
            return Optional.empty();
        }
    }

    private static boolean isSafe(Optional<URI> address) {
        if (address.isEmpty()) {
            return false;
        }
        // A name before the host is only there to pass for another site, as in https://bank.example@evil.example
        return SAFE_SCHEME.equalsIgnoreCase(address.get().getScheme()) && address.get().getHost() != null
                && address.get().getRawUserInfo() == null;
    }
}
