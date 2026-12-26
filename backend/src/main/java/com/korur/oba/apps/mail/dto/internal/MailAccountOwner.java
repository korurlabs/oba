package com.korur.oba.apps.mail.dto.internal;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.apps.mail.entity.MailAccount;
import com.korur.oba.shrine.identity.entity.User;

/**
 * The person whose mail accounts are brought in line.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 * @param user      the person
 * @param domain    the domains of their organization
 * @param localPart the part of their mailbox's address before the @, empty when their address names no mailbox
 * @param earlier   the accounts Oba opened for them before, at any address
 * @param isVisitor whether they are here now with a sign-in that names this mailbox
 */
public record MailAccountOwner(User user, MailAccountDomain domain, String localPart, List<MailAccount> earlier,
                               boolean isVisitor) {
}
