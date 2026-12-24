package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.EnumMap;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartJmapClient;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartSession;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Opens the mailboxes of the signed-in user, the first step of every mail request.
 *
 * The user's own access token is passed on to the mail server, which answers with the accounts it opens. Only
 * those accounts are ever used, so a request cannot name a mailbox of somebody else.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailboxAccessHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailboxAccessHelper.class);

    private final StalwartProperties stalwartProperties;
    private final StalwartJmapClient stalwartJmapClient;
    private final MailboxValidator mailboxValidator;
    private final LoggingService loggingService;

    /**
     * Opens the user's own mailbox and the shared ones they are in.
     *
     * @return the mailboxes, with the token that opens them
     */
    public OpenMailboxes open() {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAILBOXES_OPENING);
        // Without a mail server there is nothing to open
        mailboxValidator.ensureConfigured(stalwartProperties);
        // Only the user's own sign-in opens a mailbox
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        mailboxValidator.ensureSignedInUser(authentication);
        String accessToken = ((JwtAuthenticationToken) authentication).getToken().getTokenValue();
        // The mail server says what this sign-in opens
        StalwartSession session = stalwartJmapClient.findSession(accessToken);
        // The user's own mailbox, and the shared ones by their name
        Map<MailboxKey, StalwartAccount> accounts = selectMailboxes(session);
        OpenMailboxes mailboxes = new OpenMailboxes(accessToken, accounts);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAILBOXES_OPENED, mailboxes);
        return mailboxes;
    }

    private Map<MailboxKey, StalwartAccount> selectMailboxes(StalwartSession session) {
        StalwartAccount ownAccount = session.ownAccount();
        // Only a group of the user's own domain counts: another domain may have an info address too
        String ownDomain = ownAccount.name().substring(ownAccount.name().indexOf('@') + 1);
        Map<MailboxKey, StalwartAccount> mailboxes = new EnumMap<>(MailboxKey.class);
        for (StalwartAccount account : session.accounts()) {
            for (MailboxKey key : MailboxKey.values()) {
                boolean isShared = key != MailboxKey.OWN && !account.isPersonal();
                if (isShared && account.name().equalsIgnoreCase(key.getValue() + "@" + ownDomain)) {
                    mailboxes.put(key, account);
                }
            }
        }
        mailboxes.put(MailboxKey.OWN, ownAccount);
        return mailboxes;
    }
}
