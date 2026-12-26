package com.korur.oba.apps.mail.helper;

// 1. Framework-level
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.Optional;
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.service.MailAccountLogConstant;
import com.korur.oba.apps.mail.entity.MailAccount;
import com.korur.oba.apps.mail.repository.MailAccountRepository;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Stores whose account on the mail server it is, in a transaction of its own. The account is there whatever fails
 * after it, so the record must stay too. And a failure to store it must not end the caller's transaction, in which
 * the outbox counts its attempts.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-24
 */
@Component
@RequiredArgsConstructor
public class MailAccountRecorder {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailAccountRecorder.class);

    private final MailAccountRepository mailAccountRepository;
    private final LoggingService loggingService;

    /**
     * Stores an account, unless it is known.
     *
     * @param userId     the user it is for
     * @param mailDomain the domain of the mailbox
     * @param accountId  the mail server's id of it
     * @return whose it is, which is the user who was first
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<MailAccount> record(UUID userId, String mailDomain, String accountId) {
        loggingService.observe(LOG_PREFIX, LogLayer.HELPER, MailAccountLogConstant.RECORDING, accountId, userId);
        // By the id, because the address can change
        int inserted = mailAccountRepository.insertIfAbsent(userId, mailDomain, accountId);
        loggingService.info(LOG_PREFIX, LogLayer.HELPER, MailAccountLogConstant.RECORDED, accountId, userId,
                inserted);
        // Another request may have stored it for somebody else
        return mailAccountRepository.findByAccountId(accountId);
    }
}
