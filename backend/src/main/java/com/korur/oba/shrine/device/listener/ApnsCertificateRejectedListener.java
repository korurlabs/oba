package com.korur.oba.shrine.device.listener;

// 1. Framework-level
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.helper.ObaIncidentReporter;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.connect.apple.apns.event.ApnsCertificateRejectedEvent;
import com.korur.oba.connect.routine.core.constant.RoutineConstant;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceIncidentConstant;
import com.korur.oba.shrine.device.constant.listener.DeviceListenerLogConstant;

/**
 * Purpose:
 * Raises an incident when Apple refuses an organization's push certificate, because no Mac can be woken
 * for a lock or an erase until an admin renews it.
 *
 * Bigger picture:
 * Runs after the FAILING status committed and on the routine executor: the reporter is plainly
 * transactional, so on the committing thread it would join the finished transaction and write no
 * ticket. One incident per connection; a repeated refusal while its ticket is open writes nothing. A
 * failed report, such as an organization without a board, is logged at ERROR and not re-thrown: the
 * FAILING status on the Integrations page still shows the refusal.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class ApnsCertificateRejectedListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ApnsCertificateRejectedListener.class);

    private final ObaIncidentReporter obaIncidentReporter;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Reports the refused certificate on the organization's Ulak board.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-20
     * @updated 2026-12-20
     * @param event the committed refusal
     */
    @Async(RoutineConstant.EXECUTOR_BEAN_NAME)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onCertificateRejected(ApnsCertificateRejectedEvent event) {
        try {
            // Key the incident by connection, so repeated refusals join one ticket.
            IncidentReport report = new IncidentReport(
                    DeviceIncidentConstant.APNS_CERTIFICATE_REJECTED_KEY_PREFIX + event.connectionId(),
                    DeviceIncidentConstant.APNS_CERTIFICATE_REJECTED_TITLE,
                    DeviceIncidentConstant.APNS_CERTIFICATE_REJECTED_DESCRIPTION.formatted(event.connectionId()));
            IncidentOutcome outcome = obaIncidentReporter.report(event.organizationId(),
                    DeviceIncidentConstant.INCIDENT_SYSTEM, report);
            loggingService.info(LOG_PREFIX, LogLayer.HANDLER,
                    DeviceListenerLogConstant.APNS_CERTIFICATE_REJECTED_REPORTED, event.connectionId(), outcome);
        } catch (RuntimeException failure) {
            // The backend has no error tracker yet, so the ERROR log is where the failed report surfaces.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER,
                    DeviceListenerLogConstant.APNS_CERTIFICATE_REJECTED_REPORT_FAILED, failure, event.connectionId());
        }
    }
}
