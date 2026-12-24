package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.service.MailAccountLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailAccountDomain;
import com.korur.oba.apps.mail.entity.MailAccount;
import com.korur.oba.apps.mail.exception.ExceptionDomainMailError;
import com.korur.oba.apps.mail.helper.MailAccountQueueHelper;
import com.korur.oba.apps.mail.helper.MailAccountRecorder;
import com.korur.oba.apps.mail.helper.MailAddressHelper;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.apps.mail.repository.MailAccountRepository;
import com.korur.oba.apps.mail.service.MailAccountService;
import com.korur.oba.connect.stalwart.client.StalwartManagementClient;
import com.korur.oba.connect.stalwart.dto.StalwartUserAccount;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.exception.external.InternalProcessException;
import com.korur.oba.dojo.exception.internal.business.ValidationException;
import com.korur.oba.dojo.exception.internal.infrastructure.ServiceUnavailableException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Compares a membership with the account on the mail server and changes the account where they differ.
 *
 * An account belongs to the member's address in Oba, and only when that address is in the organization's own mail
 * domain. The server's id of every account it opens is kept, so an account is blocked whatever happened to the address.
 * A new address gets an account of its own: a user can change their address in Oba themselves, so mail never moves
 * along.
 *
 * Comparing one does not join the caller's transaction: that is the outbox's own, in which it must still be able to count a
 * failed attempt.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
public class MailAccountServiceImpl implements MailAccountService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailAccountServiceImpl.class);

    private final StalwartProperties stalwartProperties;
    private final MailAccountProperties mailAccountProperties;
    private final MailAccountRepository mailAccountRepository;
    private final MailAccountRecorder mailAccountRecorder;
    private final UserQueryService userQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final StalwartManagementClient stalwartManagementClient;
    private final MailAccountQueueHelper mailAccountQueueHelper;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public int queueAccounts(UUID organizationId, User user) {
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.QUEUEING_ALL, user.getId(),
                organizationId);
        // Without a domain nobody would get anything, which must not look like a success
        if (mailAccountProperties.findDomain(organizationId).isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.NO_DOMAIN, organizationId);
            throw new ValidationException(ExceptionDomainMailError.VAL_NO_MAIL_DOMAIN);
        }
        // Without the key every one of them would fail, hours after the administrator was told that it runs
        if (!stalwartProperties.canManageAccounts()) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.NOT_MANAGED);
            throw new ServiceUnavailableException(ExceptionDomainMailError.UPS_MAIL_UNAVAILABLE);
        }
        // Every active member, in this transaction
        return mailAccountQueueHelper.queue(null, organizationId);
    }

    @Override
    @Transactional
    public void queueAllAccounts() {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.QUEUEING_EVERYBODY);
        // Without the key every one of them would fail and be tried again for hours
        if (!stalwartProperties.canManageAccounts()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.NOT_MANAGED);
            return;
        }
        // Every active member of every organization with a mail domain
        int queued = mailAccountQueueHelper.queue(null, null);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.EVERYBODY_QUEUED, queued);
    }

    @Override
    public void syncAccount(UUID organizationId, UUID userId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.SYNCING, userId, organizationId);
        // Only a person has an account, and only in an organization with a mail domain
        Optional<MailAccountDomain> domain = mailAccountProperties.findDomain(organizationId);
        List<User> users = userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(userId));
        if (domain.isEmpty() || users.isEmpty() || users.getFirst().getKind() != UserKind.HUMAN) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.SKIPPED, userId, organizationId);
            return;
        }
        // The accounts opened for them before, and the mailbox their address names now
        User user = users.getFirst();
        List<MailAccount> earlier = mailAccountRepository.findAllByUserIdAndMailDomain(userId,
                domain.get().mailDomain());
        Optional<String> mailbox = domain.get().findMailbox(user.getEmail());
        if (mailbox.isEmpty() && earlier.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.SKIPPED, userId, organizationId);
            return;
        }
        // The accounts on the server, by the address in every spelling and by the stored ids
        List<StalwartUserAccount> named = findByAddress(domain.get(), mailbox);
        String openId = null;
        if (mailbox.isPresent() && isActiveInDomain(user, domain.get())) {
            openId = openAccount(user, domain.get(), mailbox.get(), named);
        }
        // Everything else of theirs is shut
        int blocked = blockOthers(userId, openId, named, earlier);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.SYNCED, userId, openId, blocked);
    }

    private List<StalwartUserAccount> findByAddress(MailAccountDomain domain, Optional<String> mailbox) {
        if (mailbox.isEmpty()) {
            return List.of();
        }
        return stalwartManagementClient.findAccounts(stalwartManagementClient.findDomainId(domain.mailDomain()),
                MailAddressHelper.readLocalPart(mailbox.get()));
    }

    private boolean isActiveInDomain(User user, MailAccountDomain domain) {
        if (user.getStatus() == UserStatus.DISABLED) {
            return false;
        }
        // Someone who leaves one organization keeps the mailbox while another one with the same domain has them
        for (UUID organizationId : mailAccountProperties.listOrganizations(domain)) {
            Optional<OrganizationMember> member = organizationMemberQueryService.findMember(organizationId,
                    user.getId());
            // Mail is open from the member role up, so a guest has no mailbox
            if (member.isPresent() && member.get().getStatus() == OrganizationMemberStatus.ACTIVE
                    && member.get().getRole().isAtLeast(OrganizationMemberRole.MEMBER)
                    && member.get().getOrganization().getStatus() == OrganizationStatus.ACTIVE) {
                return true;
            }
        }
        return false;
    }

    private String openAccount(User user, MailAccountDomain domain, String mailbox,
                               List<StalwartUserAccount> named) {
        StalwartUserAccount account = findOrCreateAccount(user, domain, MailAddressHelper.readLocalPart(mailbox),
                named);
        claimAccount(user.getId(), domain, account);
        // Shut by Oba earlier, or made by a sign-in before Oba knew of the person
        if (account.isBlocked()) {
            stalwartManagementClient.changeAccess(account, false);
        }
        return account.id();
    }

    private StalwartUserAccount findOrCreateAccount(User user, MailAccountDomain domain, String localPart,
                                                    List<StalwartUserAccount> named) {
        for (StalwartUserAccount account : named) {
            // The one in lower case; the others were made by a sign-in in another spelling
            if (account.name().equals(localPart)) {
                return account;
            }
        }
        return stalwartManagementClient.createAccount(stalwartManagementClient.findDomainId(domain.mailDomain()),
                localPart, buildDisplayName(user));
    }

    // An address can go to somebody else, but the mail that came to its first owner must not.
    private void claimAccount(UUID userId, MailAccountDomain domain, StalwartUserAccount account) {
        Optional<MailAccount> stored = mailAccountRepository.findByAccountId(account.id());
        // One that Oba gave to nobody can hold only mail that was sent to this address since it appeared
        if (stored.isEmpty()) {
            mailAccountRecorder.record(userId, domain.mailDomain(), account.id());
            return;
        }
        if (!userId.equals(stored.get().getUserId())) {
            loggingService.error(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.ACCOUNT_OF_ANOTHER_USER, userId,
                    account.id());
            throw new InternalProcessException(ExceptionDomainMailError.INT_ACCOUNT_TAKEN, null);
        }
    }

    private int blockOthers(UUID userId, String openId, List<StalwartUserAccount> named, List<MailAccount> earlier) {
        Map<String, StalwartUserAccount> accounts = new LinkedHashMap<>();
        for (StalwartUserAccount account : named) {
            Optional<MailAccount> stored = mailAccountRepository.findByAccountId(account.id());
            // One that was opened for somebody else follows that person's membership
            if (stored.isEmpty() || userId.equals(stored.get().getUserId())) {
                accounts.put(account.id(), account);
            }
        }
        for (MailAccount stored : earlier) {
            Optional<StalwartUserAccount> account = stalwartManagementClient.readAccount(stored.getAccountId());
            if (account.isPresent()) {
                accounts.put(account.get().id(), account.get());
            }
        }
        int blocked = 0;
        for (StalwartUserAccount account : accounts.values()) {
            if (!account.id().equals(openId) && !account.isBlocked()) {
                stalwartManagementClient.changeAccess(account, true);
                blocked++;
            }
        }
        return blocked;
    }

    private String buildDisplayName(User user) {
        String displayName = (Objects.toString(user.getProfile().getFirstName(), "") + " "
                + Objects.toString(user.getProfile().getLastName(), "")).trim();
        if (displayName.isEmpty()) {
            return MailAddressHelper.readLocalPart(user.getEmail());
        }
        return displayName;
    }
}
