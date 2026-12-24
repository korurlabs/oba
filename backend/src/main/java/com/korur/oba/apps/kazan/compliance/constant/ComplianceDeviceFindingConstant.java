package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the alert map system, the incident key and the ticket texts of a Mac that fails a device rule.
 *
 * Bigger picture:
 * The key names the Mac and the rule, so a Mac failing the same rule at every sync keeps one open ticket per rule,
 * and the key column holds 64 characters, so an overlong serial number is replaced by the start of its hash.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-24
 */
public final class ComplianceDeviceFindingConstant {

    private ComplianceDeviceFindingConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // ── Incident ────────────────────────────────────────────────────────────
    // The alert map's system key of every Ulak incident, so device findings land on the board Ulak is routed to.
    public static final String INCIDENT_SYSTEM = "ulak";
    // One open ticket per Mac and rule: ulak-device:{serial}:{rule}.
    public static final String INCIDENT_KEY_PREFIX = "ulak-device:";
    public static final String INCIDENT_KEY_SEPARATOR = ":";
    // Matches kaizen.tickets.incident_key; a serial may be 64 characters, so prefix, serial and rule can exceed it.
    public static final int INCIDENT_KEY_MAX_LENGTH = 64;

    // ── Ticket texts ────────────────────────────────────────────────────────
    public static final String TITLE_PREFIX = "Mac ";
    public static final String TITLE_FAILS = " fails the device rule ";
    public static final String LABEL_SERIAL = "Serial number: ";
    public static final String LABEL_RULE = "Device rule: ";
    public static final String DESCRIPTION_ACTION = "Fix the Mac, or ask its owner to. The next discovery sync checks "
            + "it again; while the rule keeps failing, no second ticket is opened for it.";
    public static final String LINE_BREAK = "\n";
    // The review of a finding closed because its Mac passes the rule again; the check's instant ends the first text.
    public static final String RCA_PASSED_AGAIN = "Ulak found the Mac passing this device rule again at ";
    public static final String LESSONS_LEARNED_PASSED_AGAIN = "None recorded: Ulak closed the finding itself when "
            + "the Mac passed the rule again. If it fails again, a new ticket is opened.";
    public static final String SECTION_BREAK = "\n\n";

    // ── What each rule asks of a Mac ────────────────────────────────────────
    public static final String REQUIREMENT_FILEVAULT = "FileVault must be on, so a lost Mac gives away no data.";
    public static final String REQUIREMENT_FILEVAULT_KEY_ESCROW = "The FileVault recovery key must be escrowed in "
            + "the Admin app, so the organization can unlock the Mac. A Mac encrypted before enrollment has none: "
            + "encrypt it again, or have its user create a new recovery key so that the Admin app escrows it.";
    public static final String REQUIREMENT_FIREWALL = "The application firewall must be on, so no unknown service "
            + "takes connections.";
    public static final String REQUIREMENT_OS_UPDATE = "macOS must run the latest security release of its major "
            + "version, or install it within the update window of the device baseline.";
    public static final String REQUIREMENT_OS_MINIMUM = "macOS must not be below the minimum version of the device "
            + "baseline.";
    public static final String REQUIREMENT_SIP = "System Integrity Protection must be on, so no process can change "
            + "the protected system files.";
    public static final String REQUIREMENT_GATEKEEPER = "Gatekeeper must be on, so the Mac opens only signed and "
            + "notarized apps.";
    public static final String REQUIREMENT_CHECK_IN = "The Mac must check in at least once every seven days, so its "
            + "reported state is current.";
    public static final String REQUIREMENT_BASELINE_PROFILES = "Every profile of the device baseline must be "
            + "installed, so the Mac enforces what the organization set.";
    public static final String REQUIREMENT_MACOS_VULNERABILITIES = "macOS must be updated past every security "
            + "release of its major version that fixes a published CVE, so the Mac carries no vulnerability Apple "
            + "already fixed.";
    public static final String REQUIREMENT_APP_VULNERABILITIES = "Every app the CVE feed covers, such as the "
            + "browsers and developer tools, must be updated past every version a published CVE affects.";

    // ── Missed CVEs ─────────────────────────────────────────────────────────
    // The ticket lists at most this many CVEs and gives the count of the rest, so a Mac years behind stays readable.
    public static final int MISSING_CVES_LISTED_MAX = 25;
    public static final String LABEL_MISSING_CVES = "Known CVEs this Mac still carries (";
    public static final String MISSING_CVES_COUNT_END = "): ";
    public static final String MISSING_CVES_SEPARATOR = ", ";
    public static final String MISSING_CVES_MORE_START = " and ";
    public static final String MISSING_CVES_MORE_END = " more";
}
