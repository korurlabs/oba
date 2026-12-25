package com.korur.oba.apps.mail.constant;

// 3. Java SDK
import java.util.regex.Pattern;

/**
 * Constants of the setting that gives the members of an organization their mailboxes.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
public final class MailAccountConstant {

    private MailAccountConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    public static final String SEPARATOR = ":";
    // A domain with a space or an @ in it matches no address, so nobody would get their mailbox.
    public static final Pattern DOMAIN = Pattern.compile("[^\\s@]+");

    public static final String ENTRY_INVALID = "oba.mail.accounts.domains takes organizationId:domain, or "
            + "organizationId:emailDomain:mailDomain, not %s";
    public static final String ORGANIZATION_REPEATED = "oba.mail.accounts.domains names organization %s twice";
    public static final String MAIL_DOMAIN_SHARED =
            "oba.mail.accounts.domains gives the mailboxes of %s to two email domains";
}
