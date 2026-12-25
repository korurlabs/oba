package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
        // The accounts at their address, which a sign-in may have made in more than one spelling
        List<StalwartUserAccount> named = findByAddress(owner);
        // Only somebody who works here has mail
        boolean isEntitled = isEntitled(owner);
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailAccountLogConstant.SYNCING, owner.user().getId(),
                isEntitled, named.size());
        // The one they keep, when it is there already
        Optional<StalwartUserAccount> kept = selectKept(owner, named, isEntitled);
        // Every other one of theirs
        Map<String, StalwartUserAccount> others = selectOthers(owner, named, kept);
        // Blocking comes first: it must happen even when their own account cannot be opened
        int blocked = blockAccounts(others);
        // Their own account
        Optional<String> openId = openAccount(owner, kept, isEntitled);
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

    private boolean isEntitled(MailAccountOwner owner) {
        // Without an address here there is nothing to open, and a disabled user opens nothing
        if (owner.localPart().isEmpty() || owner.user().getStatus() == UserStatus.DISABLED) {
            return false;
        }
        // Someone who leaves one organization keeps the mailbox while another one with the same domain has them
        for (UUID organizationId : mailAccountProperties.listOrganizations(owner.domain())) {
            Optional<OrganizationMember> member = organizationMemberQueryService.findMember(organizationId,
                    owner.user().getId());
            // Mail is open from the member role up, so a guest has no mailbox
            if (member.isPresent() && member.get().getStatus() == OrganizationMemberStatus.ACTIVE
                    && member.get().getRole().isAtLeast(OrganizationMemberRole.MEMBER)
                    && member.get().getOrganization().getStatus() == OrganizationStatus.ACTIVE) {
                return true;
            }
        }
        return false;
    }

    private Optional<StalwartUserAccount> selectKept(MailAccountOwner owner, List<StalwartUserAccount> named,
                                                     boolean isEntitled) {
        for (StalwartUserAccount account : named) {
            // The one in lower case; any other was made by a sign-in in another spelling
            if (isEntitled && account.name().equals(owner.localPart())) {
                return Optional.of(account);
            }
        }
        return Optional.empty();
    }

    private Map<String, StalwartUserAccount> selectOthers(MailAccountOwner owner, List<StalwartUserAccount> named,
                                                          Optional<StalwartUserAccount> kept) {
        Map<String, StalwartUserAccount> others = new LinkedHashMap<>();
        // At their address, unless it was opened for somebody else, whose own membership decides about it
        for (StalwartUserAccount account : named) {
            Optional<MailAccount> stored = mailAccountRepository.findByAccountId(account.id());
            if (stored.isEmpty() || owner.user().getId().equals(stored.get().getUserId())) {
                others.put(account.id(), account);
            }
        }
        // Opened for them before, at whatever address
        for (MailAccount stored : owner.earlier()) {
            Optional<StalwartUserAccount> account = stalwartManagementClient.readAccount(stored.getAccountId());
            // An administrator of the mail server can have deleted it
            if (account.isPresent()) {
                others.put(account.get().id(), account.get());
            }
        }
        // All but the one they keep
        if (kept.isPresent()) {
            others.remove(kept.get().id());
        }
        return others;
    }

    private int blockAccounts(Map<String, StalwartUserAccount> accounts) {
        int blocked = 0;
        for (StalwartUserAccount account : accounts.values()) {
            // Doing it twice would change nothing
            if (!account.isBlocked()) {
                stalwartManagementClient.changeAccess(account, true);
                blocked++;
            }
        }
        return blocked;
    }

    private Optional<String> openAccount(MailAccountOwner owner, Optional<StalwartUserAccount> kept,
                                         boolean isEntitled) {
        if (!isEntitled) {
            return Optional.empty();
        }
        StalwartUserAccount account;
        // Most people get theirs here for the first time
        if (kept.isPresent()) {
            account = kept.get();
        } else {
            account = stalwartManagementClient.createAccount(
                    stalwartManagementClient.findDomainId(owner.domain().mailDomain()), owner.localPart(),
                    MailAccountUtil.buildDisplayName(owner.user(), owner.localPart()));
        }
        Optional<MailAccount> stored = mailAccountRepository.findByAccountId(account.id());
        // An address can go to somebody else, but the mail that came to its first owner must not
        validator.ensureAccountOwner(stored, owner.user().getId());
        // It is written down as theirs before it opens, so that it can always be blocked
        if (stored.isEmpty()) {
            mailAccountRecorder.record(owner.user().getId(), owner.domain().mailDomain(), account.id());
        }
        // Shut by Oba earlier, or made by a sign-in before Oba knew of the person
        if (account.isBlocked()) {
            stalwartManagementClient.changeAccess(account, false);
        }
        return Optional.of(account.id());
    }
}
