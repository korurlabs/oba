package com.korur.oba.apps.kazan.compliance.service.impl;

// 1. Framework-level
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 2. Third-party
import lombok.RequiredArgsConstructor;

// 3. Java SDK
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import com.korur.oba.apps.kazan.compliance.util.ComplianceDeviceFindingKeyUtil;
import com.korur.oba.apps.kazan.ticket.dto.command.IncidentReport;
import com.korur.oba.apps.kazan.ticket.entity.Ticket;
import com.korur.oba.apps.kazan.ticket.enums.IncidentOutcome;
import com.korur.oba.apps.kazan.ticket.service.TicketQueryService;
import com.korur.oba.apps.kazan.ticket.service.TicketService;
import com.korur.oba.dojo.exception.internal.infrastructure.ApplicationException;
import com.korur.oba.dojo.logging.enums.LogLayer;
import com.korur.oba.dojo.logging.enums.LogPrefix;
import com.korur.oba.dojo.logging.service.LoggingService;

/**
 * Purpose:
 * Implements {@link ComplianceDeviceFindingService}: one incident report per failed rule of each Mac, and the close
 * of each open finding whose rule passes again.
 *
 * Bigger picture:
 * Both methods suspend any transaction of their caller, so {@link ObaIncidentReporter#report} and
 * {@link TicketService#closeResolvedIncident}, which are plain transactional, open a new transaction for each finding.
 * A refused report or a failed close rolls back only its own transaction: it never marks the caller's transaction for
 * rollback, so a posture stored before the findings stays stored.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
@Service
@RequiredArgsConstructor
public class ComplianceDeviceFindingServiceImpl implements ComplianceDeviceFindingService {

    // Tags every log line of this service with its class.
    private static final LogPrefix LOG_PREFIX = LogPrefix.fromClass(ComplianceDeviceFindingServiceImpl.class);

    // Opens the P1 incident ticket of a finding, one open ticket per key.
    private final ObaIncidentReporter obaIncidentReporter;

    // Reads the open finding tickets of the rules the Macs pass, in one query.
    private final TicketQueryService ticketQueryService;

    // Closes the ticket of a finding whose rule passes again.
    private final TicketService ticketService;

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
     * ERROR with its error code, any other failure at ERROR with its cause, and the next finding is still reported.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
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
        // Record how many reports failed, so a missing board shows in one line besides each error.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FINDINGS_REPORTED, organizationId, failedReports);
    }

    /**
     * Purpose:
     * Reports each failed rule of each Mac and counts the reports that failed.
     *
     * Bigger picture:
     * A refusal, such as an organization without a board for Ulak incidents, was already logged where it was thrown,
     * so it is logged here with its error code only, at ERROR, since a Mac's finding that reaches no ticket is a gap
     * someone must close. Any other failure is unexpected and is logged at ERROR with its cause. Both feed the alerting
     * on error logs, since the backend has no error tracker yet. Neither is
     * rethrown: the other findings still deserve their tickets, and the posture of the check is already decided.
     * The next sync reports the finding again, since its rule still fails.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-22
     * @updated 2026-12-24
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
                    // rule-10-no-op -- reason: logged as an error for the alerting on error logs, such as an
                    // organization without a board for Ulak incidents; one Mac's refused report must not stop the
                    // other findings or roll back the sync, and the next sync reports this finding again.
                    loggingService.error(LOG_PREFIX, LogLayer.SERVICE, FINDING_REPORT_REFUSED, organizationId,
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

    /**
     * Closes the open finding of every rule a Mac passes again.
     *
     * Step 1 - Leave the caller's transaction:
     * The method runs outside any transaction, so each close gets its own and a failure cannot reach the caller's.
     *
     * Step 2 - Find the open findings of the passed rules:
     * Only a PASS closes a finding; an UNKNOWN rule leaves its ticket open. The keys of every passed rule are read in
     * one query.
     *
     * Step 3 - Close each one:
     * A failed close is logged at ERROR with its cause, and the next finding is still closed.
     *
     * @docType GUIDE
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId the organization of the Macs
     * @param postures       how each Mac did on every device rule
     */
    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void closePassedRules(UUID organizationId, List<ComplianceDevicePostureInternal> postures) {
        // Record whose Macs are looked at and how many were checked.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FINDINGS_CLOSING, organizationId, postures.size());
        // A finding ticket is known by its key, so build the key of every rule a Mac passes.
        Map<String, ComplianceDevicePostureInternal> macOfEachPassedRuleKey = buildMacOfEachPassedRuleKey(postures);
        // Read the tickets still open under any of those keys, in one query.
        List<Ticket> openFindings = findOpenFindings(organizationId, macOfEachPassedRuleKey);
        // Close each one on its own, and count the closes that failed.
        int failedCloses = closeEachFinding(organizationId, openFindings, macOfEachPassedRuleKey);
        // Record how many open findings passed again and how many closes failed.
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, FINDINGS_CLOSED, organizationId, openFindings.size(),
                failedCloses);
    }

    /**
     * Purpose:
     * Builds the incident key of every rule a Mac passes, each with the Mac it was built for.
     *
     * Bigger picture:
     * A rule that cannot be judged says nothing about the Mac, so only a PASS may close its finding.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param postures how each Mac did on every device rule
     * @return the Mac of each passed rule's incident key
     */
    private Map<String, ComplianceDevicePostureInternal> buildMacOfEachPassedRuleKey(
            List<ComplianceDevicePostureInternal> postures) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "buildMacOfEachPassedRuleKey");
        Map<String, ComplianceDevicePostureInternal> macOfEachPassedRuleKey = new HashMap<>();
        // Look at every Mac checked.
        for (ComplianceDevicePostureInternal posture : postures) {
            // Look at every rule of the Mac.
            for (ComplianceDeviceRuleResultInternal ruleResult : posture.results()) {
                // Only a passed rule may close its finding.
                if (ruleResult.outcome() == ComplianceDeviceRuleOutcome.PASS) {
                    macOfEachPassedRuleKey.put(ComplianceDeviceFindingKeyUtil.buildIncidentKey(
                            posture.serialNumber(), ruleResult.ruleKey()), posture);
                }
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "buildMacOfEachPassedRuleKey");
        return macOfEachPassedRuleKey;
    }

    /**
     * Purpose:
     * Reads the open tickets under the keys of the passed rules, in one query.
     *
     * Bigger picture:
     * Without a passed rule there is no key to look for, so the database is not asked.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId         the organization of the Macs
     * @param macOfEachPassedRuleKey the Mac of each passed rule's incident key
     * @return the open finding tickets, empty when none
     */
    private List<Ticket> findOpenFindings(UUID organizationId,
                                          Map<String, ComplianceDevicePostureInternal> macOfEachPassedRuleKey) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "findOpenFindings");
        // No passed rule, no key to look for.
        if (macOfEachPassedRuleKey.isEmpty()) {
            loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "findOpenFindings");
            return List.of();
        }
        List<Ticket> openFindings = ticketQueryService.getOpenIncidentTicketsByKeys(organizationId,
                macOfEachPassedRuleKey.keySet());
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "findOpenFindings");
        return openFindings;
    }

    /**
     * Purpose:
     * Closes each open finding of a passed rule and counts the closes that failed.
     *
     * Bigger picture:
     * The review names the instant of the check, so the ticket says when the Mac was found fixed. A failed close is
     * logged at ERROR with its cause, for the alerting on error logs, and not rethrown: the other findings still
     * deserve their close, and the posture of the check is already stored. The next sync tries the close again,
     * since the rule still passes.
     *
     * @docType STANDARD
     * @author Merthan Tukus
     * @since 2026-12-24
     * @updated 2026-12-24
     * @param organizationId         the organization of the Macs
     * @param openFindings           the open finding tickets of the passed rules
     * @param macOfEachPassedRuleKey the Mac of each passed rule's incident key
     * @return how many closes failed
     */
    private int closeEachFinding(UUID organizationId, List<Ticket> openFindings,
                                 Map<String, ComplianceDevicePostureInternal> macOfEachPassedRuleKey) {
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_STARTING, "closeEachFinding");
        int failedCloses = 0;
        // Close every open finding whose rule passes again.
        for (Ticket openFinding : openFindings) {
            ComplianceDevicePostureInternal posture = macOfEachPassedRuleKey.get(
                    openFinding.getIncident().getIncidentKey());
            String rca = ComplianceDeviceFindingConstant.RCA_PASSED_AGAIN + posture.checkedAt() + ".";
            try {
                boolean closed = ticketService.closeResolvedIncident(organizationId, openFinding.getId(), rca,
                        ComplianceDeviceFindingConstant.LESSONS_LEARNED_PASSED_AGAIN);
                loggingService.info(LOG_PREFIX, LogLayer.SERVICE, FINDING_CLOSED, organizationId, posture.deviceId(),
                        openFinding.getKey(), closed);
            } catch (RuntimeException failure) {
                failedCloses++;
                // rule-10-no-op -- reason: logged as an error for the alerting on error logs; one Mac's failed close
                // must not stop the other closes or roll back the sync, and the next sync tries it again.
                loggingService.error(LOG_PREFIX, LogLayer.SERVICE, FINDING_CLOSE_FAILED, failure, organizationId,
                        posture.deviceId(), openFinding.getKey());
            }
        }
        loggingService.observe(LOG_PREFIX, LogLayer.SERVICE, STEP_FINISHED, "closeEachFinding");
        return failedCloses;
    }
}
