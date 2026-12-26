package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.service.MailAccountLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailAccountOwner;
import com.korur.oba.apps.mail.entity.MailAccount;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.apps.mail.repository.MailAccountRepository;
import com.korur.oba.apps.mail.util.MailAccountUtil;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.client.StalwartManagementClient;
import com.korur.oba.connect.stalwart.dto.StalwartUserAccount;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberRole;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Changes the accounts on the mail server where they differ from what a person may have.
 *
 * It goes by the server's id of every account Oba opened, so an account is blocked whatever happened to the address.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@Component
@RequiredArgsConstructor
public class MailAccountSyncHelper {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailAccountSyncHelper.class);

    private final MailAccountProperties mailAccountProperties;
    private final MailAccountRepository mailAccountRepository;
    private final MailAccountRecorder mailAccountRecorder;
    private final MailboxValidator validator;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final StalwartManagementClient stalwartManagementClient;
    private final LoggingService loggingService;

    /**
     * Leaves a person who may have mail with one open account, at their present address, and anybody else with none.
     *
     * @param owner the person
     */
    public void sync(MailAccountOwner owner) {
        // Only somebody who works here has mail, under one name; a sign-in can have made others in another spelling
        Optional<String> openName = findOpenName(owner);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailAccountLogConstant.SYNCING, owner.user().getId(),
                openName.isPresent(), owner.earlier().size());
        // Blocking comes first, by the stored ids: it must happen even when the address leads to nothing usable
        int blocked = blockAccounts(readEarlier(owner), openName);
        // The accounts at their address, which a sign-in may have made in more than one spelling
        List<StalwartUserAccount> named = findByAddress(owner);
        // Those that Oba opened for nobody are theirs too
        blocked += blockAccounts(selectUnknown(named), openName);
        // The one they keep, when it is there already
        Optional<StalwartUserAccount> kept = selectKept(named, openName);
        // Their own account
        Optional<String> openId = openAccount(owner, kept, openName);
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailAccountLogConstant.SYNCED, owner.user().getId(),
                openId.orElse(null), blocked);
    }

    private List<StalwartUserAccount> findByAddress(MailAccountOwner owner) {
        // An address outside the organization's domain names no mailbox
        if (owner.localPart().isEmpty()) {
            return List.of();
        }
        return stalwartManagementClient.findAccounts(
                stalwartManagementClient.findDomainId(owner.domain().mailDomain()), owner.localPart());
    }

    private Optional<String> findOpenName(MailAccountOwner owner) {
        // Without an address here there is nothing to open, and a disabled user opens nothing
        if (owner.localPart().isEmpty() || owner.user().getStatus() == UserStatus.DISABLED) {
            return Optional.empty();
        }
        // Someone who leaves one organization keeps the mailbox while another one with the same domain has them
        for (UUID organizationId : mailAccountProperties.listOrganizations(owner.domain())) {
            Optional<OrganizationMember> member = organizationMemberQueryService.findMember(organizationId,
                    owner.user().getId());
            // Mail is open from the member role up, so a guest has no mailbox
            if (member.isPresent() && member.get().getStatus() == OrganizationMemberStatus.ACTIVE
                    && member.get().getRole().isAtLeast(OrganizationMemberRole.MEMBER)
                    && member.get().getOrganization().getStatus() == OrganizationStatus.ACTIVE) {
                return Optional.of(owner.localPart());
            }
        }
        return Optional.empty();
    }

    private List<StalwartUserAccount> readEarlier(MailAccountOwner owner) {
        List<StalwartUserAccount> accounts = new ArrayList<>();
        // Opened for them before, at whatever address
        for (MailAccount stored : owner.earlier()) {
            Optional<StalwartUserAccount> account = stalwartManagementClient.readAccount(stored.getAccountId());
            // An administrator of the mail server can have deleted it
            if (account.isPresent()) {
                accounts.add(account.get());
            }
        }
        return accounts;
    }

    private List<StalwartUserAccount> selectUnknown(List<StalwartUserAccount> named) {
        List<StalwartUserAccount> unknown = new ArrayList<>();
        // One that was opened for somebody else is left to that person's own membership
        for (StalwartUserAccount account : named) {
            if (mailAccountRepository.findByAccountId(account.id()).isEmpty()) {
                unknown.add(account);
            }
        }
        return unknown;
    }

    private Optional<StalwartUserAccount> selectKept(List<StalwartUserAccount> named, Optional<String> openName) {
        for (StalwartUserAccount account : named) {
            if (openName.equals(Optional.of(account.name()))) {
                return Optional.of(account);
            }
        }
        return Optional.empty();
    }

    private int blockAccounts(List<StalwartUserAccount> accounts, Optional<String> openName) {
        int blocked = 0;
        for (StalwartUserAccount account : accounts) {
            // All but the one they keep; doing it twice would change nothing
            if (!account.isBlocked() && !openName.equals(Optional.of(account.name()))) {
                stalwartManagementClient.changeAccess(account, true);
                blocked++;
            }
        }
        return blocked;
    }

    private Optional<String> openAccount(MailAccountOwner owner, Optional<StalwartUserAccount> kept,
                                         Optional<String> openName) {
        if (openName.isEmpty()) {
            return Optional.empty();
        }
        boolean isKnown = kept.isPresent() && mailAccountRepository.findByAccountId(kept.get().id()).isPresent();
        // Oba cannot see which mailbox a sign-in will name at another domain. Mail in one that its owner cannot open
        // would never be read, so it waits until they come for it
        if (!isKnown && !owner.domain().isSignInDomain() && !owner.isVisitor()) {
            return Optional.empty();
        }
        String displayName = MailAccountUtil.buildDisplayName(owner.user(), owner.localPart());
        StalwartUserAccount account;
        // Most people get theirs here for the first time
        if (kept.isPresent()) {
            account = kept.get();
        } else {
            account = stalwartManagementClient.createAccount(
                    stalwartManagementClient.findDomainId(owner.domain().mailDomain()), owner.localPart(),
                    displayName);
        }
        Optional<MailAccount> stored = mailAccountRepository.findByAccountId(account.id());
        // An address can go to somebody else, but the mail that came to its first owner must not
        validator.ensureAccountOwner(stored, owner.user().getId());
        // It is written down as theirs before it opens, so that it can always be blocked; a new one is shut too
        if (stored.isEmpty()) {
            validator.ensureAccountOwner(mailAccountRecorder.record(owner.user().getId(),
                    owner.domain().mailDomain(), account.id()), owner.user().getId());
        }
        // New, shut by Oba earlier, or made by a sign-in before Oba knew of the person
        if (account.isBlocked() || stored.isEmpty()) {
            // One that a sign-in made has no name, and others would see the bare address
            stalwartManagementClient.openAccount(account, displayName);
        }
        return Optional.of(account.id());
    }
}
