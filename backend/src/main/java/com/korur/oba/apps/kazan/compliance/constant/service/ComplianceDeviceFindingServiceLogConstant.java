package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages of the device findings: the tickets opened for the rules a Mac fails, and read back.
 *
 * Bigger picture:
 * A Mac is named by its device ID, never by its serial number, so no message carries the incident key, which holds
 * the serial.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public final class ComplianceDeviceFindingServiceLogConstant {

    private ComplianceDeviceFindingServiceLogConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // Logged when the failed rules of an organization's Macs start to be reported.
    public static final String FINDINGS_REPORTING = "Reporting device findings: organizationId={}, devices={}";

    // Logged for each failed rule reported, with whether a ticket was opened or one was already open.
    public static final String FINDING_REPORTED =
            "Device finding reported: organizationId={}, deviceId={}, ruleKey={}, outcome={}";

    // Logged when the report of a failed rule is refused, for example because no board takes Ulak incidents.
    public static final String FINDING_REPORT_REFUSED =
            "Reporting a device finding was refused: organizationId={}, deviceId={}, ruleKey={}, errorCode={}";

    // Logged when the report of a failed rule fails unexpectedly; the cause is logged with it.
    public static final String FINDING_REPORT_FAILED =
            "Reporting a device finding failed: organizationId={}, deviceId={}, ruleKey={}";

    // Logged after every failed rule of the organization's Macs was handed to the reporter.
    public static final String FINDINGS_REPORTED =
            "Device findings reported: organizationId={}, failedReports={}";

    // Logged when the passed rules of an organization's Macs start to close their open findings.
    public static final String FINDINGS_CLOSING = "Closing passed device findings: organizationId={}, devices={}";

    // Logged for each open finding whose rule passes again, with whether its ticket was closed.
    public static final String FINDING_CLOSED =
            "Passed device finding handled: organizationId={}, deviceId={}, ticketKey={}, closed={}";

    // Logged when closing the finding of a passed rule fails; the cause is logged with it.
    public static final String FINDING_CLOSE_FAILED =
            "Closing a passed device finding failed: organizationId={}, deviceId={}, ticketKey={}";

    // Logged after every open finding whose rule passes again was handed to Kazan.
    public static final String FINDINGS_CLOSED =
            "Passed device findings handled: organizationId={}, openFindings={}, failedCloses={}";

    // Logged when the ticket of one failed rule starts to be put together.
    public static final String INCIDENT_REPORT_BUILDING = "Building a device finding ticket: ruleKey={}";

    // Logged when the ticket of one failed rule is put together.
    public static final String INCIDENT_REPORT_BUILT = "Built a device finding ticket: ruleKey={}";

    // Logged when the section listing a ticket's missed CVEs starts to be built, with their count only.
    public static final String MISSING_CVES_SECTION_BUILDING = "Building the missed CVEs section: missingCves={}";

    // Logged when the section listing a ticket's missed CVEs is built.
    public static final String MISSING_CVES_SECTION_BUILT = "Built the missed CVEs section: missingCves={}";

    // Logged when an open finding ticket starts to be read back as a finding; a ticket key names no Mac.
    public static final String FINDING_READING = "Reading a device finding ticket: ticketKey={}";

    // Logged when an open finding ticket is read back as a finding.
    public static final String FINDING_READ = "Read a device finding ticket: ticketKey={}, ruleKey={}";

    // Logged when the open findings of a set of Macs are asked for.
    public static final String OPEN_FINDINGS_FINDING = "Finding open device findings: organizationId={}, devices={}";

    // Logged when the open findings of a set of Macs are found.
    public static final String OPEN_FINDINGS_FOUND =
            "Open device findings found: organizationId={}, devices={}, findings={}";

    // Logged when the latest rule outcomes of a set of Macs are asked for; counts only, no organization or Mac.
    public static final String LATEST_OUTCOMES_FINDING = "Finding latest device rule outcomes: devices={}";

    // Logged when the latest rule outcomes are found, with how many of the Macs have a check.
    public static final String LATEST_OUTCOMES_FOUND = "Latest device rule outcomes found: devices={}, checked={}";

    // Logged when a step of reading open findings starts.
    public static final String STEP_STARTING = "Starting a device finding step: step={}";

    // Logged when a step of reading open findings finishes.
    public static final String STEP_FINISHED = "Finished a device finding step: step={}";
}
