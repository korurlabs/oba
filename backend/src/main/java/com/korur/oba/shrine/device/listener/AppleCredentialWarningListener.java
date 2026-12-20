package com.korur.oba.shrine.device.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.connect.apple.event.AppleCredentialEndingEvent;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.listener.AppleCredentialEndingListenerLogConstant;
import com.korur.oba.shrine.device.service.AppleCredentialWarningService;

/**
 * Purpose:
 * Emails the OWNERs and ADMINs when a credential of their organization's Apple connection ends soon or has
 * ended, beside the ticket {@link AppleCredentialEndingListener} opens, because not every admin watches the
 * board.
 *
 * Bigger picture:
 * The daily check publishes the event outside any transaction, so the service's own transaction records
 * the warning and its emails. A failure is logged at ERROR and not re-thrown: the check has stored the
 * connection's status, the ticket and the banner in Ulak still warn, and the next daily run tries again
 * because nothing was recorded.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleCredentialWarningListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleCredentialWarningListener.class);

    private final AppleCredentialWarningService appleCredentialWarningService;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Emails the warning of the ending credential.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param event the ending credential
     */
    @EventListener
    public void onCredentialEnding(AppleCredentialEndingEvent event) {
        try {
            appleCredentialWarningService.warnAdmins(event);
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; a re-throw would
            // skip the connection's other ending credentials, the ticket and the Ulak banner still warn, and
            // the next daily run emails again because the rolled-back warning was not recorded.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER,
                    AppleCredentialEndingListenerLogConstant.WARNING_EMAIL_FAILED, failure, event.connectionId(),
                    event.credential());
        }
    }
}
