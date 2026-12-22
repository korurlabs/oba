package com.korur.oba.apps.kazan.compliance.constant.service;

/**
 * Purpose:
 * Holds the log messages of the device findings: the tickets opened for the rules a Mac fails.
 *
 * Bigger picture:
 * A Mac is named by its device ID, never by its serial number, so no message carries the incident key, which holds
 * the serial.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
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

    // Logged when the ticket of one failed rule starts to be put together.
    public static final String INCIDENT_REPORT_BUILDING = "Building a device finding ticket: ruleKey={}";

    // Logged when the ticket of one failed rule is put together.
    public static final String INCIDENT_REPORT_BUILT = "Built a device finding ticket: ruleKey={}";
}
