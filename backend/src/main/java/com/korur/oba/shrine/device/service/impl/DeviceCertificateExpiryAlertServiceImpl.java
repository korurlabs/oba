package com.korur.oba.shrine.device.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;

// 2. Third-party
import lombok.RequiredArgsConstructor;
import org.apache.commons.codec.digest.DigestUtils;

// 3. Java SDK
import java.time.LocalDate;
import java.time.ZoneOffset;

// 4. Internal
import com.korur.oba.apps.kazan.alertroute.constant.AlertIncidentConstant;
import com.korur.oba.apps.kazan.alertroute.helper.ObaIncidentReporter;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;
import com.korur.oba.shrine.device.constant.DeviceRenewalConstant;
import com.korur.oba.shrine.device.constant.service.DeviceCertificateExpiryAlertServiceLogConstant;
import com.korur.oba.shrine.device.entity.DeviceEnrollment;
import com.korur.oba.shrine.device.service.DeviceCertificateExpiryAlertService;

/**
 * Purpose:
 * Raises the ticket for an ending Mac identity; see {@link DeviceCertificateExpiryAlertService}.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-20
 * @updated 2026-12-20
 */
@Service
@RequiredArgsConstructor
public class DeviceCertificateExpiryAlertServiceImpl implements DeviceCertificateExpiryAlertService {

    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(DeviceCertificateExpiryAlertServiceImpl.class);

    private final ObaIncidentReporter obaIncidentReporter;
    private final LoggingService loggingService;

    @Override
    public IncidentOutcome reportEndingEnrollment(DeviceEnrollment ending) {
        // Record what was asked; the serial goes into the ticket, never into the log.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE,
                DeviceCertificateExpiryAlertServiceLogConstant.EXPIRY_REPORTING, ending.getId());
        // One key per Mac, within the key column, so the reporter keeps one open ticket per Mac.
        String key = buildIncidentKey(ending.getAttestedSerialNumber());
        // The ticket names the Mac by its serial and says when it drops out and what to do.
        IncidentReport report = buildIncidentReport(ending, key);
        // One open ticket per Mac on the organization's board for Ulak incidents.
        IncidentOutcome outcome = obaIncidentReporter.report(ending.getOrganizationId(),
                DeviceRenewalConstant.INCIDENT_SYSTEM, report);
        // Record the outcome with ids only.
        loggingService.info(LOG_PREFIX, LogLayer.SERVICE, DeviceCertificateExpiryAlertServiceLogConstant.EXPIRY_REPORTED,
                ending.getId(), ending.getOrganizationId(), ending.getIdentityCertificateNotAfter(), outcome);
        return outcome;
    }

    private static IncidentReport buildIncidentReport(DeviceEnrollment ending, String key) {
        String serialNumber = ending.getAttestedSerialNumber();
        String title = DeviceRenewalConstant.TITLE_PREFIX + serialNumber + DeviceRenewalConstant.TITLE_ENDS_ON
                + LocalDate.ofInstant(ending.getIdentityCertificateNotAfter(), ZoneOffset.UTC);
        String description = DeviceRenewalConstant.DESCRIPTION_INTRO
                + DeviceRenewalConstant.SECTION_BREAK
                + DeviceRenewalConstant.LABEL_SERIAL + serialNumber
                + DeviceRenewalConstant.LINE_BREAK
                + DeviceRenewalConstant.LABEL_ENDS_AT + ending.getIdentityCertificateNotAfter()
                + DeviceRenewalConstant.SECTION_BREAK
                + DeviceRenewalConstant.DESCRIPTION_ACTION;
        // The serial is at most 64 characters, so the title stays far below the ticket limit; cut anyway.
        String cutTitle = title;
        if (cutTitle.length() > AlertIncidentConstant.TITLE_MAX_LENGTH) {
            cutTitle = cutTitle.substring(0, AlertIncidentConstant.TITLE_MAX_LENGTH);
        }
        return new IncidentReport(key, cutTitle, description);
    }

    private static String buildIncidentKey(String serialNumber) {
        String key = DeviceRenewalConstant.INCIDENT_KEY_PREFIX + serialNumber;
        if (key.length() <= DeviceRenewalConstant.INCIDENT_KEY_MAX_LENGTH) {
            return key;
        }
        // A serial too long for the key column is replaced by the start of its SHA-256: the key stays the same
        // for the same Mac, so one open ticket per Mac still holds, and two Macs share a key only on a collision
        // of 188 bits. Real Apple serials are 10 to 12 characters and keep the readable key.
        int hashLength = DeviceRenewalConstant.INCIDENT_KEY_MAX_LENGTH
                - DeviceRenewalConstant.INCIDENT_KEY_PREFIX.length();
        return DeviceRenewalConstant.INCIDENT_KEY_PREFIX + DigestUtils.sha256Hex(serialNumber).substring(0, hashLength);
    }
}
