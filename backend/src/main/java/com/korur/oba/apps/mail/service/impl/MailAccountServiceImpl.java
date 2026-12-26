package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.service.MailAccountLogConstant;
import com.korur.oba.apps.mail.dto.internal.MailAccountDomain;
import com.korur.oba.apps.mail.dto.internal.MailAccountOwner;
import com.korur.oba.apps.mail.entity.MailAccount;
import com.korur.oba.apps.mail.helper.MailAccountSyncHelper;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.apps.mail.repository.MailAccountRepository;
import com.korur.oba.apps.mail.service.MailAccountService;
import com.korur.oba.apps.mail.util.MailAccountUtil;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.shrine.identity.enums.UserKind;
import com.korur.oba.shrine.identity.service.UserQueryService;

/**
 * Finds out whose mail accounts are to be brought in line.
 *
 * An account belongs to the member's address in Oba, and only when that address is in the organization's own mail
 * domain. A new address gets an account of its own, because the mail of one address never moves along to another.
 *
 * There is no @Transactional on purpose: a failure would mark the outbox's own transaction for rollback, in which it
 * must still count the failed attempt.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-25
 */
@Service
@RequiredArgsConstructor
public class MailAccountServiceImpl implements MailAccountService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailAccountServiceImpl.class);

    private final MailAccountProperties mailAccountProperties;
    private final MailAccountRepository mailAccountRepository;
    private final MailAccountSyncHelper syncHelper;
    private final UserQueryService userQueryService;
    private final LoggingService loggingService;

    @Override
    public void syncAccount(UUID organizationId, UUID userId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.SYNC_REQUESTED, userId,
                organizationId);
        // Only an organization with a mail domain has mailboxes
        Optional<MailAccountDomain> domain = mailAccountProperties.findDomain(organizationId);
        // Somebody who was deleted since can still have an open account
        List<User> users = userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(userId));
        // The person with their address and their earlier accounts
        Optional<MailAccountOwner> owner = selectOwner(domain, users, false);
        // The mail server is asked only about somebody who has a mailbox or could have one
        syncOwner(owner, organizationId, userId);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.SYNC_COMPLETED, userId,
                organizationId);
    }

    @Override
    public boolean hasAccount(UUID organizationId, UUID userId) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.ACCOUNT_LOOKUP, userId,
                organizationId);
        // Only an organization with a mail domain has mailboxes
        Optional<MailAccountDomain> domain = mailAccountProperties.findDomain(organizationId);
        // What is written down of them
        boolean hasAccount = isStored(domain, userId);
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.ACCOUNT_LOOKED_UP, userId,
                hasAccount);
        return hasAccount;
    }

    @Override
    public void openAccount(UUID organizationId, UUID userId) {
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.OPENING_FOR_VISITOR, userId,
                organizationId);
        // Only an organization with a mail domain has mailboxes
        Optional<MailAccountDomain> domain = mailAccountProperties.findDomain(organizationId);
        // The person who is signed in
        List<User> users = userQueryService.getUserEntitiesByIdsIncludingDeleted(organizationId, List.of(userId));
        // With their address and their earlier accounts
        Optional<MailAccountOwner> owner = selectOwner(domain, users, true);
        // The account is made when it is not there
        syncOwner(owner, organizationId, userId);
        // Their membership may have ended meanwhile, and its own sync may have come before the account was open
        syncAccount(organizationId, userId);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.OPENED_FOR_VISITOR, userId,
                organizationId);
    }

    private boolean isStored(Optional<MailAccountDomain> domain, UUID userId) {
        if (domain.isEmpty()) {
            return false;
        }
        return !mailAccountRepository.findAllByUserIdAndMailDomain(userId, domain.get().mailDomain()).isEmpty();
    }

    private Optional<MailAccountOwner> selectOwner(Optional<MailAccountDomain> domain, List<User> users,
                                                   boolean isVisitor) {
        // An agent reads no mail
        if (domain.isEmpty() || users.isEmpty() || users.getFirst().getKind() != UserKind.HUMAN) {
            return Optional.empty();
        }
        User user = users.getFirst();
        String localPart = MailAccountUtil.readLocalPart(domain.get().findMailbox(user.getEmail()));
        List<MailAccount> earlier = mailAccountRepository.findAllByUserIdAndMailDomain(user.getId(),
                domain.get().mailDomain());
        // An address elsewhere and no account from before leave nothing to do
        if (localPart.isEmpty() && earlier.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new MailAccountOwner(user, domain.get(), localPart, earlier, isVisitor));
    }

    private void syncOwner(Optional<MailAccountOwner> owner, UUID organizationId, UUID userId) {
        if (owner.isEmpty()) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.SKIPPED, userId, organizationId);
            return;
        }
        syncHelper.sync(owner.get());
    }
}
