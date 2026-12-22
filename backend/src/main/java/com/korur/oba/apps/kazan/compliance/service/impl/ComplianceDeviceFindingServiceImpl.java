package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.List;
import java.util.UUID;

// 4. Internal
import static com.korur.oba.apps.kazan.compliance.constant.service.ComplianceDeviceFindingServiceLogConstant.*;

import com.korur.oba.apps.kazan.alertroute.helper.ObaIncidentReporter;
import com.korur.oba.apps.kazan.compliance.constant.ComplianceDeviceFindingConstant;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDevicePostureInternal;
import com.korur.oba.apps.kazan.compliance.dto.internal.ComplianceDeviceRuleResultInternal;
import com.korur.oba.apps.kazan.compliance.enums.ComplianceDeviceRuleOutcome;
import com.korur.oba.apps.kazan.compliance.mapper.ComplianceDeviceFindingMapper;
import com.korur.oba.apps.kazan.compliance.service.ComplianceDeviceFindingService;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Implements {@link ComplianceDeviceFindingService}: one incident report per failed rule of each Mac.
 *
 * Bigger picture:
 * The method suspends any transaction of its caller, so {@link ObaIncidentReporter#report}, which is plain
 * transactional, opens a new transaction for each finding. A refused report rolls back only its own transaction: it
 * never marks the caller's transaction for rollback, so a posture stored before the findings stays stored.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
@Service
@RequiredArgsConstructor
public class ComplianceDeviceFindingServiceImpl implements ComplianceDeviceFindingService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDeviceFindingServiceImpl.class);

    // Opens the P1 incident ticket of a finding, one open ticket per key.
    private final ObaIncidentReporter obaIncidentReporter;

    // Puts together the key, title and description of a finding's ticket.
    private final ComplianceDeviceFindingMapper deviceFindingMapper;

    // Records each finding reported and every report that failed, naming the Mac by its device ID.
    private final LoggingService loggingService;

    /**
     * Reports every failed rule of the organization's Macs.
     *
     * Step 1 - Leave the caller's transaction:
     * The method runs outside any transaction, so each report gets its own and a failure cannot reach the caller's.
     *
     * Step 2 - Report each failed rule:
     * A FAIL opens a ticket, or finds its open one; PASS and UNKNOWN report nothing. A refused report is logged at
     * WARN with its error code, any other failure at ERROR with its cause, and the next finding is still reported.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization of the Macs
     * @param postures       how each Mac did on every device rule
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void reportFailedRules(UUID organizationId, List<ComplianceDevicePostureInternal> postures) {
        // Record whose Macs are reported and how many were checked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FINDINGS_REPORTING, organizationId, postures.size());
        // Open a ticket for each rule a Mac fails, each report on its own, and count the reports that failed.
        int failedReports = reportEachFailedRule(organizationId, postures);
        // Record how many reports failed, so a missing board shows in one line besides each warning.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FINDINGS_REPORTED, organizationId, failedReports);
    }

    /**
     * Purpose:
     * Reports each failed rule of each Mac and counts the reports that failed.
     *
     * Bigger picture:
     * A refusal, such as an organization without a board for Ulak incidents, was already logged where it was thrown,
     * so it is logged here at WARN with its error code only. Any other failure is unexpected and is logged at ERROR
     * with its cause, for the alerting on error logs, since the backend has no error tracker yet. Neither is
     * rethrown: the other findings still deserve their tickets, and the posture of the check is already decided.
     * The next sync reports the finding again, since its rule still fails.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-22
     * @param organizationId the organization of the Macs
     * @param postures       how each Mac did on every device rule
     * @return how many reports failed
     */
    private int reportEachFailedRule(UUID organizationId, List<ComplianceDevicePostureInternal> postures) {
        int failedReports = 0;
        // Look at every Mac checked.
        for (ComplianceDevicePostureInternal posture : postures) {
            // Look at every rule of the Mac.
            for (ComplianceDeviceRuleResultInternal result : posture.results()) {
                // Only a failed rule is a finding; a pass or a rule that could not be judged reports nothing.
                if (result.outcome() != ComplianceDeviceRuleOutcome.FAIL) {
                    continue;
                }
                IncidentReport report = deviceFindingMapper.toIncidentReport(posture.serialNumber(), result.ruleKey());
                try {
                    IncidentOutcome outcome = obaIncidentReporter.report(organizationId,
                            ComplianceDeviceFindingConstant.INCIDENT_SYSTEM, report);
                    loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FINDING_REPORTED, organizationId,
                            posture.deviceId(), result.ruleKey(), outcome);
                } catch (ApplicationException refusal) {
                    failedReports++;
                    // rule-10-no-op -- reason: the refusal was logged where it was thrown, such as an organization
                    // without a board for Ulak incidents; one Mac's refused report must not stop the other findings
                    // or roll back the sync, and the next sync reports this finding again.
                    loggingService.warn(LOG_PREFIX, LogLayer.SERVICE, FINDING_REPORT_REFUSED, organizationId,
                            posture.deviceId(), result.ruleKey(), refusal.getErrorCode());
                } catch (RuntimeException failure) {
                    failedReports++;
                    // rule-10-no-op -- reason: logged as an error for the alerting on error logs; one Mac's failed
                    // report must not stop the other findings or roll back the sync, and the next sync reports this
                    // finding again.
                    loggingService.error(LOG_PREFIX, LogLayer.SERVICE, FINDING_REPORT_FAILED, failure, organizationId,
                            posture.deviceId(), result.ruleKey());
                }
            }
        }
        return failedReports;
    }
}
