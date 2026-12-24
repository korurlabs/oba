package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.service.MailAccountLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailAccountDomain;
import com.korur.oba.apps.mail.helper.MailAddressHelper;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.apps.mail.service.MailAccountService;
import com.korur.oba.connect.stalwart.client.StalwartManagementClient;
import com.korur.oba.connect.stalwart.dto.StalwartUserAccount;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.enums.UserStatus;
import com.korur.oba.shrine.identity.service.UserQueryService;
import com.korur.oba.shrine.organization.entity.OrganizationMember;
import com.korur.oba.shrine.organization.enums.OrganizationMemberStatus;
import com.korur.oba.shrine.organization.enums.OrganizationStatus;
import com.korur.oba.shrine.organization.service.OrganizationMemberQueryService;

/**
 * Compares a membership with the account on the mail server and changes the account where they differ.
 *
 * An account belongs to the member's address in Oba, and only when that address is in the organization's own mail
 * domain. Oba's data is only read.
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

    private final MailAccountProperties mailAccountProperties;
    private final UserQueryService userQueryService;
    private final OrganizationMemberQueryService organizationMemberQueryService;
    private final StalwartManagementClient stalwartManagementClient;
    private final LoggingService loggingService;

    @Override
    public void syncAccount(UUID organizationId, UUID userId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.SYNCING, userId, organizationId);
        // Only a person with an address in the organization's mail domain has an account
        Optional<MailAccountDomain> domain = mailAccountProperties.findDomain(organizationId);
        List<User> users = userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(userId));
        if (domain.isEmpty() || users.isEmpty() || !isEntitled(users.getFirst(), domain.get())) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.SKIPPED, userId, organizationId);
            return;
        }
        // The membership and the account as they are now
        User user = users.getFirst();
        boolean isActive = isActiveInDomain(user, domain.get());
        String localPart = MailAddressHelper.readLocalPart(user.getEmail());
        String domainId = stalwartManagementClient.findDomainId(domain.get().mailDomain());
        Optional<StalwartUserAccount> account = stalwartManagementClient.findAccount(domainId, localPart);
        // Create, open or block the account where they differ
        String change = applyDifference(user, isActive, domainId, localPart, account);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.SYNCED, userId, change);
    }

    private boolean isEntitled(User user, MailAccountDomain domain) {
        return user.getKind() == UserKind.HUMAN
                && user.getEmail().toLowerCase(Locale.ROOT).endsWith("@" + domain.emailDomain());
    }

    private boolean isActiveInDomain(User user, MailAccountDomain domain) {
        if (user.getStatus() == UserStatus.DISABLED) {
            return false;
        }
        // Someone who leaves one organization keeps the mailbox while another one with the same domain has them
        for (UUID organizationId : mailAccountProperties.listOrganizations(domain)) {
            Optional<OrganizationMember> member = organizationMemberQueryService.findMember(organizationId,
                    user.getId());
            if (member.isPresent() && member.get().getStatus() == OrganizationMemberStatus.ACTIVE
                    && member.get().getOrganization().getStatus() == OrganizationStatus.ACTIVE) {
                return true;
            }
        }
        return false;
    }

    private String applyDifference(User user, boolean isActive, String domainId, String localPart,
                                   Optional<StalwartUserAccount> account) {
        if (account.isEmpty()) {
            if (!isActive) {
                return "none";
            }
            stalwartManagementClient.createAccount(domainId, localPart, buildDisplayName(user));
            return "created";
        }
        if (account.get().isBlocked() != isActive) {
            return "none";
        }
        stalwartManagementClient.changeAccess(account.get(), !isActive);
        if (isActive) {
            return "opened";
        }
        return "blocked";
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
