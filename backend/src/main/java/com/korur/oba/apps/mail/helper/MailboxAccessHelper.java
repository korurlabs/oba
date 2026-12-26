package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Component;

// 2. Third-party
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;

// 4. Internal
import com.korur.oba.apps.mail.constant.MailboxExceptionLogConstant;
import com.korur.oba.apps.mail.constant.service.MailboxServiceLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailAccountDomain;
import com.korur.oba.apps.mail.dto.internal.OpenMailboxes;
import com.korur.oba.apps.mail.enums.MailboxKey;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.apps.mail.service.MailAccountService;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartJmapClient;
import com.korur.oba.connect.stalwart.dto.StalwartAccount;
import com.korur.oba.connect.stalwart.dto.StalwartSession;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.external.InternalProcessException;
import com.korur.oba.dojo.exception.internal.auth.ForbiddenException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.dojo.security.constant.SecurityConstant;
import com.korur.oba.shrine.organization.entity.OrganizationMember;

/**
 * Opens the mailboxes of the signed-in user, the first step of every mail request.
 *
 * The address in the user's token has to be the mailbox of the member the request acts for. Then the token is passed
 * on to the mail server, which answers with the accounts it opens. Only those accounts are ever used, so a request
 * cannot name a mailbox of somebody else.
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
    private final MailAccountService mailAccountService;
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
        Jwt token = mailboxValidator.ensureSignedInUser(SecurityContextHolder.getContext().getAuthentication());
        // The mailbox belongs to a member of the active organization
        OrganizationMember member = mailboxValidator.ensureMember(
                request.getAttribute(SecurityConstant.REQUEST_ATTRIBUTE_ORGANIZATION_MEMBER));
        // The mail server believes the address in the token, so Oba first checks that it is the member's own
        mailboxValidator.ensureOwnMailbox(token.getClaimAsString(CLAIM_MAILBOX), findOwnMailbox(member));
        // At their first visit the mailbox is made before the mail server sees the sign-in: several sign-ins at once
        // would each make it there, and all but one of them would fail
        openAccount(isFirstVisit(member), member);
        // The mail server says what this sign-in opens
        Optional<StalwartSession> found = findSession(token.getTokenValue());
        // A mailbox that is still shut is opened, also when another request of the same visit is about to do so
        openAccount(found.isEmpty(), member);
        // With the mailbox open now
        StalwartSession session = selectSession(found, token.getTokenValue());
        // Their own mailbox, and the shared ones by their name
        Map<MailboxKey, StalwartAccount> accounts = selectMailboxes(session);
        // What the user may open in this request, held together with their token
        OpenMailboxes mailboxes = new OpenMailboxes(token.getTokenValue(), accounts);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailboxServiceLogConstant.MAILBOXES_OPENED, mailboxes);
        return mailboxes;
    }

    private Optional<String> findOwnMailbox(OrganizationMember member) {
        Optional<MailAccountDomain> domain = mailAccountProperties.findDomain(member.getOrganization().getId());
        // In an organization without a mail domain nobody has a mailbox
        if (domain.isEmpty()) {
            return Optional.empty();
        }
        return domain.get().findMailbox(member.getUser().getEmail());
    }

    private Optional<StalwartSession> findSession(String accessToken) {
        try {
            return Optional.of(stalwartJmapClient.findSession(accessToken));
        } catch (ForbiddenException exception) {
            // rule-10-no-op -- reason: the mailbox is shut, and the next steps open it or refuse.
            return Optional.empty();
        }
    }

    private boolean isFirstVisit(OrganizationMember member) {
        return !mailAccountService.hasAccount(member.getOrganization().getId(), member.getUser().getId());
    }

    private void openAccount(boolean isNeeded, OrganizationMember member) {
        // Without Oba's own key only an administrator of the mail server can open one
        if (!isNeeded || !stalwartProperties.canManageAccounts()) {
            return;
        }
        try {
            mailAccountService.openAccount(member.getOrganization().getId(), member.getUser().getId());
        } catch (InternalProcessException exception) {
            // The address was a colleague's before, whose mail stays closed to them; the reason is logged already
            throw new ForbiddenException(ExceptionDomainMailError.SEC_NO_MAILBOX);
        }
    }

    private StalwartSession selectSession(Optional<StalwartSession> found, String accessToken) {
        // Almost always
        if (found.isPresent()) {
            return found.get();
        }
        try {
            return stalwartJmapClient.findSession(accessToken);
        } catch (ForbiddenException exception) {
            // Signed in, but the mailbox stays shut
            loggingService.warn(LOG_PREFIX, LogLayer.HELPER, MailboxExceptionLogConstant.MAILBOX_SHUT);
            throw new ForbiddenException(ExceptionDomainMailError.SEC_NO_MAILBOX);
        }
    }

    private Map<MailboxKey, StalwartAccount> selectMailboxes(StalwartSession session) {
        StalwartAccount ownAccount = session.ownAccount();
        // Only a group of the user's own domain counts: another domain may have an info address too
        String ownDomain = ownAccount.name().substring(ownAccount.name().indexOf('@') + 1);
        Map<MailboxKey, StalwartAccount> mailboxes = new EnumMap<>(MailboxKey.class);
        // Look through everything the token opens
        for (StalwartAccount account : session.accounts()) {
            // Compare it with the mailboxes the Mail app knows
            for (MailboxKey key : MailboxKey.values()) {
                boolean isShared = key != MailboxKey.OWN && !account.isPersonal();
                // A shared mailbox is a group, so a person whose name is info does not count
                if (isShared && account.name().equalsIgnoreCase(key.buildSharedAddress(ownDomain))) {
                    mailboxes.put(key, account);
                }
            }
        }
        mailboxes.put(MailboxKey.OWN, ownAccount);
        return mailboxes;
    }
}
