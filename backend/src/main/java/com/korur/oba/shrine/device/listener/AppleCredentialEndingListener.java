package com.korur.oba.shrine.device.listener;

// 1. Framework-level
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.time.LocalDate;
import java.time.ZoneOffset;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.helper.ObaIncidentReporter;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.connect.apple.enums.AppleExpiringCredential;
import com.korur.oba.connect.apple.event.AppleCredentialEndingEvent;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.AppleCredentialEndingIncidentConstant;
import com.korur.oba.shrine.device.constant.listener.AppleCredentialEndingListenerLogConstant;

/**
 * Purpose:
 * Opens a ticket when a credential of an organization's Apple connection ends soon or has ended, so an
 * admin renews it before Macs stop enrolling, receiving commands or escrowing recovery keys.
 *
 * Bigger picture:
 * The daily check publishes the event outside any transaction, after it stored the connection's status,
 * so the reporter's own transaction writes the ticket. The key holds the connection and the credential:
 * while its ticket is open a repeated report writes nothing. A failed report, such as an organization
 * without a board, is logged at ERROR and not re-thrown, because the connection's status on the
 * Integrations page still shows an ended credential and the next daily run reports again.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Component
@RequiredArgsConstructor
public class AppleCredentialEndingListener {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(AppleCredentialEndingListener.class);

    private final ObaIncidentReporter obaIncidentReporter;
    private final LoggingService loggingService;

    /**
     * Purpose:
     * Reports the ending credential on the organization's Ulak board.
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
            // The ticket names the credential, its end and what to do, never a key or certificate body.
            IncidentReport report = buildReport(event);
            // Open it on the board the alert map gives Ulak, once while it is open.
            IncidentOutcome outcome = obaIncidentReporter.report(event.organizationId(),
                    AppleCredentialEndingIncidentConstant.INCIDENT_SYSTEM, report);
            // Record the outcome with ids only.
            loggingService.info(LOG_PREFIX, LogLayer.HANDLER,
                    AppleCredentialEndingListenerLogConstant.CREDENTIAL_ENDING_REPORTED, event.connectionId(),
                    event.credential(), event.notAfter(), outcome);
        } catch (RuntimeException failure) {
            // rule-10-no-op -- reason: logged as an error for the alerting on error logs; the check has
            // stored the connection's status, which the Integrations page shows, a re-throw would skip the
            // reports of the connection's other ending credentials, and the next daily run reports again.
            loggingService.error(LOG_PREFIX, LogLayer.HANDLER,
                    AppleCredentialEndingListenerLogConstant.CREDENTIAL_ENDING_REPORT_FAILED, failure,
                    event.connectionId(), event.credential());
        }
    }

    private static IncidentReport buildReport(AppleCredentialEndingEvent event) {
        AppleExpiringCredential credential = event.credential();
        String key = AppleCredentialEndingIncidentConstant.INCIDENT_KEY_PREFIX + event.connectionId()
                + AppleCredentialEndingIncidentConstant.INCIDENT_KEY_SEPARATOR + credential.getIncidentKeyName();
        String title = credential.getDisplayName() + AppleCredentialEndingIncidentConstant.TITLE_ENDS_ON
                + LocalDate.ofInstant(event.notAfter(), ZoneOffset.UTC);
        String description = AppleCredentialEndingIncidentConstant.DESCRIPTION_INTRO + credential.getConsequence()
                + AppleCredentialEndingIncidentConstant.SECTION_BREAK
                + AppleCredentialEndingIncidentConstant.LABEL_CREDENTIAL + credential.getDisplayName()
                + AppleCredentialEndingIncidentConstant.LINE_BREAK
                + AppleCredentialEndingIncidentConstant.LABEL_CONNECTION + event.connectionId()
                + AppleCredentialEndingIncidentConstant.LINE_BREAK
                + AppleCredentialEndingIncidentConstant.LABEL_ENDS_AT + event.notAfter()
                + AppleCredentialEndingIncidentConstant.SECTION_BREAK
                + credential.getAction();
        return new IncidentReport(key, title, description);
    }
}
