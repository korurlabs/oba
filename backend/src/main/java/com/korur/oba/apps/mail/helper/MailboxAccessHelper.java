package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

// 2. Third-party
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.EnumMap;
import java.util.Map;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartJmapClient;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartSession;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.shrine.organization.entity.OrganizationMember;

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

    // The address of the mailbox, which only an administrator can set in Keycloak.
    private static final String CLAIM_MAILBOX = "mail_address";

    private final StalwartProperties stalwartProperties;
    // Of the current request; it holds the member the access check let through.
    private final HttpServletRequest request;
    private final MailAccountProperties mailAccountProperties;
    private final StalwartJmapClient stalwartJmapClient;
    private final MailboxValidator mailboxValidator;
    private final LoggingService loggingService;

    /**
     * Opens the user's own mailbox and the shared ones they are in.
     *
     * @return the mailboxes, with the token that opens them
     * @throws ForbiddenException SEC_NO_MAILBOX when the sign-in does not name the user's own mailbox, or it is shut
     */
    public OpenMailboxes open() {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAILBOXES_OPENING);
        // Without a mail server there is nothing to open
        mailboxValidator.ensureConfigured(stalwartProperties);
        // Only the user's own sign-in opens a mailbox
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        mailboxValidator.ensureSignedInUser(authentication);
        Jwt token = ((JwtAuthenticationToken) authentication).getToken();
        // And only their own mailbox in this organization
        ensureOwnMailbox(token);
        String accessToken = token.getTokenValue();
        // The mail server says what this sign-in opens
        StalwartSession session = findSession(accessToken);
        // The user's own mailbox, and the shared ones by their name
        Map<MailboxKey, StalwartAccount> accounts = selectMailboxes(session);
        OpenMailboxes mailboxes = new OpenMailboxes(accessToken, accounts);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAILBOXES_OPENED, mailboxes);
        return mailboxes;
    }

    private StalwartSession findSession(String accessToken) {
        try {
            return stalwartJmapClient.findSession(accessToken);
        } catch (ForbiddenException exception) {
            // Signed in, but the mailbox is shut: Oba has not opened it yet, or it belonged to somebody else
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.MAILBOX_SHUT);
            throw new ForbiddenException(ExceptionDomainMailError.SEC_NO_MAILBOX);
        }
    }

    private void ensureOwnMailbox(Jwt token) {
        if (!(request.getAttribute(SecurityConstant.REQUEST_ATTRIBUTE_ORGANIZATION_MEMBER)
                instanceof OrganizationMember member)) {
            // Every mail endpoint asks for a member, so this is a mistake in Oba and never opens anything
            loggingService.error(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.MEMBER_UNKNOWN);
            throw new ForbiddenException(ExceptionDomainMailError.SEC_NO_MAILBOX);
        }
        mailboxValidator.ensureOwnMailbox(token.getClaimAsString(CLAIM_MAILBOX), member,
                mailAccountProperties.findDomain(member.getOrganization().getId()));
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
