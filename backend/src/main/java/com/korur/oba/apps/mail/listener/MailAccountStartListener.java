package com.korur.oba.apps.mail.listener;

// 1. Framework-level
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.UUID;

// 4. Internal
import com.korur.oba.apps.mail.constant.service.MailAccountLogConstant;
import com.korur.oba.apps.mail.service.MailAccountQueueService;
import com.korur.oba.dojo.logging.constant.LoggingConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.mdc.LoggingMdc;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Brings every mail account in line when Oba starts. The mail domain of an organization is a setting, so a new one
 * takes effect at a start, and mail to somebody whose account is not there by then is lost: the server takes it and
 * has nowhere to put it.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-24
 * @updated 2026-12-25
 */
@Component
@RequiredArgsConstructor
public class MailAccountStartListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(MailAccountStartListener.class);

    private final MailAccountQueueService mailAccountQueueService;
    private final LoggingService loggingService;

    /**
     * Queues every account. One that is in line stays as it is, so each start and each instance can do it.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void queueAccountsOnStart() {
        // One id for the whole start, so its lines can be read together
        LoggingMdc.putManaged(LoggingConstant.KEY_REQUEST_ID, UUID.randomUUID().toString());
        try {
            // Only queued here: the outbox asks the mail server later
            mailAccountQueueService.queueAllAccounts();
        } catch (RuntimeException exception) {
            // rule-10-no-op -- reason: the rest of Oba must start without mail; the log says how to try again
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER, MailAccountLogConstant.START_FAILED, exception);
        } finally {
            // The thread goes on with other work
            LoggingMdc.clearManagedContext();
        }
    }
}
