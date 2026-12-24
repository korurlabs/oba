package com.korur.oba.apps.mail.helper;

// 3. Java SDK
import java.util.Locale;

/**
 * Reads mail addresses.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
public final class MailAddressHelper {

    private MailAddressHelper() {
        throw new UnsupportedOperationException("Helper class should not be instantiated");
    }

    /**
     * Reads the part of an address before the @, which names the account within its domain.
     *
     * @param address the address
     * @return that part, in lower case
     */
    public static String readLocalPart(String address) {
        return address.substring(0, address.lastIndexOf('@')).toLowerCase(Locale.ROOT);
    }
}
