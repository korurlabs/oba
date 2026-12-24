package com.korur.oba.apps.mail.dto.internal;

// 3. Java SDK
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;

/**
 * The mailboxes one request may use, with the user's own token that opens them. It lives for that request only.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 * @param accessToken the signed-in user's own access token
 * @param accounts    the mail server's account of each mailbox the user may open; always holds their own
 */
public record OpenMailboxes(String accessToken, Map<MailboxKey, StalwartAccount> accounts) {

    /**
     * Returns the id of the user's own mailbox.
     *
     * @return the mail server's account id
     */
    public String ownAccountId() {
        return accounts.get(MailboxKey.OWN).id();
    }

    /**
     * Returns the user's own address.
     *
     * @return the address
     */
    public String ownAddress() {
        return accounts.get(MailboxKey.OWN).name();
    }

    /**
     * Names the mailboxes without the token, so it cannot reach a log.
     */
    @Override
    public String toString() {
        return "OpenMailboxes" + accounts.keySet();
    }
}
