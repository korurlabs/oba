package com.korur.oba.connect.stalwart.properties;

// 2. Third-party
import lombok.Getter;
import lombok.Setter;

/**
 * Settings of the Stalwart mail server, bound from oba.integrations.stalwart.
 *
 * Everything defaults to off: without an address Oba has no mail and calls nothing.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Getter
@Setter
public class StalwartProperties {

    // The address Oba reaches the mail server at, inside the cluster. Its public address is never used here.
    private String internalUrl = "";

    // The key Oba manages accounts with. It is never used for a person's mail. Never logged; the class has no
    // toString on purpose.
    private String managementApiKey = "";

    /**
     * Tells whether Oba can create and block accounts.
     *
     * @return true when the address and the key are set
     */
    public boolean canManageAccounts() {
        return hasKey(isConfigured());
    }

    /**
     * Tells whether there is a mail server to call.
     *
     * @return true when the address is set
     */
    public boolean isConfigured() {
        return internalUrl != null && !internalUrl.isBlank();
    }

    /**
     * Joins the server's address and a path.
     *
     * @param path the path, starting with a slash
     * @return the whole address, with one slash between the two
     */
    public String buildAddress(String path) {
        // Setting the address with or without a slash at the end makes no difference
        return internalUrl.trim().replaceFirst("/$", "") + path;
    }

    private boolean hasKey(boolean isConfigured) {
        // A key alone is of no use without a server
        return isConfigured && managementApiKey != null && !managementApiKey.isBlank();
    }
}
