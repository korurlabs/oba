package com.korur.oba.apps.kazan.compliance.constant;

/**
 * Purpose:
 * Holds the texts of the evidence Kazan records for each check of a managed Mac.
 *
 * Bigger picture:
 * The title names the Mac and the description lists every rule with its outcome and observed value, then the
 * baseline, so the evidence on a DEVICES control reads without opening anything else.
 *
 * @docType STANDARD
 * @author Merthan Tukus
 * @since 2026-12-22
 * @updated 2026-12-22
 */
public final class ComplianceDevicePostureEvidenceConstant {

    private ComplianceDevicePostureEvidenceConstant() {
        throw new UnsupportedOperationException("Constant class should not be instantiated");
    }

    // Title and opening sentence of the evidence; the serial number follows.
    public static final String TITLE_PREFIX = "Device posture of Mac ";
    public static final String CHECKED_AT = ", checked at ";

    // The Markdown table of the rules: one row per rule with its outcome and the value it was judged on.
    public static final String TABLE_HEADER = "\n\n| Rule | Outcome | Observed |\n| --- | --- | --- |";
    public static final String CELL_SEPARATOR = " | ";
    public static final String ROW_START = "\n| ";
    public static final String ROW_END = " |";
    public static final String NOT_REPORTED = "not reported";

    // A pipe in a value the Mac reported would end its table cell, so it is escaped.
    public static final String PIPE = "|";
    public static final String ESCAPED_PIPE = "\\|";

    // A line break in a value the Mac reported would end its table row, so each one becomes a space.
    public static final String CARRIAGE_RETURN_LINE_FEED = "\r\n";
    public static final String CARRIAGE_RETURN = "\r";
    public static final String LINE_FEED = "\n";
    public static final String LINE_BREAK_REPLACEMENT = " ";

    // The baseline sentence after the table.
    public static final String BASELINE_FILEVAULT = "\n\nChecked against the baseline: FileVault required ";
    public static final String BASELINE_FIREWALL = ", firewall enabled ";
    public static final String BASELINE_SCREEN_LOCK = ", screen lock after ";
    public static final String BASELINE_PASSWORD = " seconds, password length at least ";
    public static final String BASELINE_UPDATE_DEADLINE = ", update deadline ";
    public static final String BASELINE_MINIMUM_MACOS = " days, minimum macOS ";
    public static final String SENTENCE_END = ".";

    // Separates the installed profile identifiers in their observed value.
    public static final String PROFILE_SEPARATOR = ", ";
}
