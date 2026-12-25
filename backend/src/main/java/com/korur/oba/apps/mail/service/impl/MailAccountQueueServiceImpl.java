package com.korur.oba.apps.mail.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.service.MailAccountLogConstant;
import com.korur.oba.apps.mail.dto.response.MailAccountSyncResponse;
import com.korur.oba.apps.mail.helper.MailAccountQueueHelper;
import com.korur.oba.apps.mail.mapper.MailAccountMapper;
import com.korur.oba.apps.mail.properties.MailAccountProperties;
import com.korur.oba.apps.mail.service.MailAccountQueueService;
import com.korur.oba.apps.mail.validator.MailboxValidator;
import com.korur.oba.connect.stalwart.properties.StalwartProperties;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.identity.entity.User;

/**
 * Checks that mail accounts can be managed before it queues them. All events of one request are stored together or not
 * at all.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-25
 * @updated 2026-12-25
 */
@Service
@RequiredArgsConstructor
public class MailAccountQueueServiceImpl implements MailAccountQueueService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailAccountQueueServiceImpl.class);

    private final StalwartProperties stalwartProperties;
    private final MailAccountProperties mailAccountProperties;
    private final MailboxValidator validator;
    private final MailAccountQueueHelper queueHelper;
    private final MailAccountMapper mapper;
    private final LoggingService loggingService;

    @Override
    @Transactional
    public MailAccountSyncResponse queueAccounts(UUID organizationId, User user) {
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.ALL_REQUESTED, user.getId(),
                organizationId);
        // An administrator of an organization without mail is told so
        validator.ensureMailDomain(mailAccountProperties.findDomain(organizationId), organizationId);
        // And so is one of an Oba that cannot open accounts
        validator.ensureManaged(stalwartProperties.canManageAccounts());
        // Every active member
        int queued = queueHelper.queue(null, organizationId);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.ALL_QUEUED, organizationId,
                user.getId(), queued);
        return mapper.toSyncResponse(queued);
    }

    @Override
    @Transactional
    public void queueAllAccounts() {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.EVERYBODY_REQUESTED);
        // Every active member of every organization with a mail domain
        queueEverybody(stalwartProperties.canManageAccounts());
    }

    private void queueEverybody(boolean canManageAccounts) {
        // Without the key every one of them would fail and be tried again for hours
        if (!canManageAccounts) {
            loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.EVERYBODY_SKIPPED);
            return;
        }
        int queued = queueHelper.queue(null, null);
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, MailAccountLogConstant.EVERYBODY_QUEUED, queued);
    }
}
